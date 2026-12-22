/*
 * Copyright 2017-2026 original authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.micronaut.mongodb.dev;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.event.CommandListener;
import com.mongodb.event.CommandStartedEvent;
import io.micronaut.configuration.mongo.core.CodecRegistryBuilder;
import io.micronaut.configuration.mongo.core.DefaultMongoConfiguration;
import io.micronaut.configuration.mongo.core.dev.RetainedMongoClient;
import io.micronaut.context.ApplicationContext;
import io.micronaut.context.ApplicationContextBuilder;
import io.micronaut.context.BeanRegistration;
import io.micronaut.context.BeanWatchNotifier;
import io.micronaut.context.RuntimeBeanDefinition;
import io.micronaut.context.env.DevelopmentMode;
import io.micronaut.context.env.PropertySource;
import io.micronaut.context.event.BeanCreatedEventListener;
import io.micronaut.context.reload.ClassChange;
import io.micronaut.context.reload.ClassChangeEvent;
import io.micronaut.context.reload.ReloadStrategy;
import io.micronaut.inject.BeanDefinition;
import io.micronaut.mongodb.testcontainers.MongoDb;
import io.micronaut.runtime.context.scope.refresh.ConfigurationRefresher;
import io.micronaut.runtime.context.scope.refresh.RefreshResult;
import org.bson.Document;
import org.bson.codecs.configuration.CodecRegistry;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Runs a context in development mode against a MongoDB server, without the development runtime, and changes its
 * configuration in place, as a changed configuration file does in development mode.
 */
class MongoConfigurationReloadTest {

    private static final int CHANGED_POOL_SIZE = 7;

    @Test
    void theClientsOverRetainedClientsWriteUuidsWithTheConfiguredRepresentation() {
        try (ApplicationContext context = builder(Map.of("mongodb.uuid-representation", "STANDARD")).start()) {
            UUID first = UUID.randomUUID();
            MongoCollection<Document> uuids = context.getBean(MongoClient.class).getDatabase("dev").getCollection("uuids");
            uuids.drop();
            uuids.insertOne(new Document("_id", first));
            assertEquals(first, uuids.find().first().get("_id", UUID.class));

            UUID second = UUID.randomUUID();
            com.mongodb.reactivestreams.client.MongoClient reactive = context.getBean(com.mongodb.reactivestreams.client.MongoClient.class);
            Mono.from(reactive.getDatabase("dev").getCollection("uuids").insertOne(new Document("_id", second))).block();
            assertEquals(2L, uuids.countDocuments(new Document("_id", new Document("$in", List.of(first, second)))));
            assertEquals(2, retained(context).size(), "both clients run on retained clients");
        }
    }

    @Test
    void aChangeInPlaceRecreatesAClientThatOwnsItsDriverClient() {
        String uri = MongoDb.getProperties().get("mongodb.uri");
        String changedUri = otherHost(uri);
        CountingListener listener = new CountingListener();
        try (ApplicationContext context = builder(Map.of()).singletons(listener).start()) {
            com.mongodb.reactivestreams.client.MongoClient client = context.getBean(com.mongodb.reactivestreams.client.MongoClient.class);
            ping(client);
            assertTrue(retained(context).isEmpty(), "a listener keeps the client from being retained");
            assertTrue(listener.started.get() > 0);

            RefreshResult result = change(context, changedUri);
            assertFalse(result.requiresRestart(), "the change is applied in place");
            com.mongodb.reactivestreams.client.MongoClient changed = context.getBean(com.mongodb.reactivestreams.client.MongoClient.class);
            assertNotSame(client, changed, "the client is created again from the changed configuration");
            ping(changed);
            assertEquals(new ConnectionString(changedUri).getHosts(), hosts(changed), "the next operation reaches the configured server");
        }
    }

    @Test
    void aChangeInPlaceRequiresARestartWhenTheContextCannotRecreateTheClients() {
        String uri = MongoDb.getProperties().get("mongodb.uri");
        try (ApplicationContext context = builder(Map.of()).beanDependencyTrackingEnabled(false).start()) {
            MongoClient client = context.getBean(MongoClient.class);
            client.getDatabase("admin").runCommand(new Document("ping", 1));

            // a context that does not track bean dependencies recreates nothing: the client stays with the previous
            // values, so the change cannot be applied in place
            RefreshResult result = change(context, withMaxPoolSize(uri));
            assertEquals(CHANGED_POOL_SIZE, context.getBean(DefaultMongoConfiguration.class).buildSettings().getConnectionPoolSettings().getMaxSize(),
                "the configuration is rebound with settings the client does not have");
            assertTrue(result.requiresRestart(), "the client could not be created again");
            assertSame(client, context.getBean(MongoClient.class));
        }
    }

    @Test
    void aListenerDefinitionAddedInPlaceRecreatesTheClientsOfTheSameContext() {
        try (ApplicationContext context = builder(Map.of()).start()) {
            MongoClient client = context.getBean(MongoClient.class);
            client.getDatabase("admin").runCommand(new Document("ping", 1));
            List<RetainedMongoClient> retained = retained(context);
            assertEquals(1, retained.size(), "no listener: the client runs on a retained client");

            // a listener added in place: the configuration receives it, and the client built again from it sends it
            // the next commands, on a driver client of its own
            CountingListener listener = new CountingListener();
            context.registerSingleton(CommandListener.class, listener);
            BeanDefinition<CommandListener> definition = context.getBeanDefinition(CommandListener.class);
            ((BeanWatchNotifier) context).notifyDefinitionChange(List.of(), List.of(definition));
            MongoClient withListener = context.getBean(MongoClient.class);
            assertNotSame(client, withListener, "the client is created again for the added listener");
            withListener.getDatabase("admin").runCommand(new Document("ping", 1));
            assertTrue(listener.started.get() > 0, "the added listener receives the next command");
            assertEquals(retained, retained(context), "the retained client, which received no listener, stays");
            // a removed definition is followed by a restart of the application, as MongoReloadTest covers: the context
            // has no way to retire a definition in place
        }
    }

    @Test
    void aSyncClientWhoseSettingsAListenerChangedConnectsWithThoseSettings() {
        String changedUri = otherHost(MongoDb.getProperties().get("mongodb.uri"));
        BeanCreatedEventListener<Object> addressListener = event -> event.getBean() instanceof MongoClientSettings settings
            ? MongoClientSettings.builder(settings).applyConnectionString(new ConnectionString(changedUri)).build()
            : event.getBean();
        try (ApplicationContext context = builder(Map.of()).singletons(addressListener).start()) {
            // the settings bean still comes from the default factory, but the retained configuration does not
            // build what the listener made of it: the client is not retained, and connects where the listener said
            MongoClient client = context.getBean(MongoClient.class);
            client.getDatabase("admin").runCommand(new Document("ping", 1));
            assertEquals(new ConnectionString(changedUri).getHosts(), client.getClusterDescription().getClusterSettings().getHosts().stream()
                .map(address -> address.getHost() + ':' + address.getPort()).toList());
            assertTrue(retained(context).isEmpty(), "a retained client would not have the settings of the listener");
        }
    }

    @Test
    void aChangeInPlaceRequiresARestartWhenSettingsTheApplicationRegisteredAtRuntimeReadTheChangedValues() {
        String changedUri = withMaxPoolSize(MongoDb.getProperties().get("mongodb.uri"));
        try (ApplicationContext context = builder(Map.of()).build()) {
            // settings the application supplies through a definition of its own, from the values under mongodb
            context.registerBeanDefinition(RuntimeBeanDefinition.builder(MongoClientSettings.class, () -> MongoClientSettings.builder()
                .applyConnectionString(new ConnectionString(context.getRequiredProperty("mongodb.uri", String.class)))
                .build()).singleton(true).replaces(MongoClientSettings.class).build());
            context.start();
            MongoClient client = context.getBean(MongoClient.class);
            client.getDatabase("admin").runCommand(new Document("ping", 1));
            MongoClientSettings settings = context.getBean(MongoClientSettings.class);
            assertTrue(context.findBeanRegistration(settings).orElseThrow().getBeanDefinition() instanceof RuntimeBeanDefinition<?>,
                "the client uses the settings of the application");

            // the context cannot create the settings anew, so the client could only be created again with the
            // previous URI: the change requires a restart
            RefreshResult result = change(context, changedUri);
            assertTrue(result.requiresRestart(), "settings registered at runtime cannot follow the change");
            assertSame(settings, context.getBean(MongoClientSettings.class));
        }
    }

    @Test
    void aRetiredLoaderWarnsOfABuilderRegisteredAtRuntimeThatKeepsItsCache() {
        CodecRegistry registry = MongoClientSettings.getDefaultCodecRegistry();
        CodecRegistryBuilder codecs = configuration -> registry;
        Logger logger = (Logger) LoggerFactory.getLogger("io.micronaut.configuration.mongo.core.dev.DevelopmentMongoReloader");
        ListAppender<ILoggingEvent> log = new ListAppender<>();
        log.start();
        logger.addAppender(log);
        try (ApplicationContext context = ApplicationContext.builder().properties(properties(Map.of())).build()) {
            context.registerSingleton(CodecRegistryBuilder.class, codecs);
            context.start();
            MongoClient client = context.getBean(MongoClient.class);
            List<RetainedMongoClient> retained = retained(context);

            // a synthetic event: the development runtime of Micronaut retires a classloader only when it restarts the
            // application, but another launcher could retire one in place
            context.publishEvent(new ClassChangeEvent(this, Set.of(new ClassLoader(getClass().getClassLoader()) { }), context.getClassLoader(),
                List.of(new ClassChange("example.Book", ClassChange.Kind.MODIFIED)), ReloadStrategy.RELOAD));
            assertNotSame(client, context.getBean(MongoClient.class));
            assertEquals(retained, retained(context));
            // the context can only hand back the same instance, and a watcher cannot ask for a restart
            assertSame(codecs, context.getBean(DefaultMongoConfiguration.class).getCodecRegistryBuilder());
            assertEquals(1, log.list.stream().filter(event -> event.getLevel() == Level.WARN
                && event.getFormattedMessage().contains("restart the application")).count());
        } finally {
            logger.detachAppender(log);
        }
    }

    private static ApplicationContextBuilder builder(Map<String, String> properties) {
        return ApplicationContext.builder().properties(properties(properties));
    }

    private static Map<String, Object> properties(Map<String, String> properties) {
        Map<String, Object> all = new HashMap<>(MongoDb.getProperties());
        all.putAll(properties);
        all.put(DevelopmentMode.PROPERTY, "true");
        return all;
    }

    private static RefreshResult change(ApplicationContext context, String uri) {
        // taken first: the refresher compares with what the environment resolved when it was created
        ConfigurationRefresher refresher = context.getBean(ConfigurationRefresher.class);
        context.getEnvironment().addPropertySource(PropertySource.of("changed", Map.of("mongodb.uri", uri), Integer.MAX_VALUE));
        return refresher.refresh();
    }

    /**
     * The URI of the same server with a pool size of its own, which the configuration keeps in the settings it builds,
     * wherever the server runs.
     */
    private static String withMaxPoolSize(String uri) {
        return uri + (uri.contains("?") ? "&" : "?") + "maxPoolSize=" + CHANGED_POOL_SIZE;
    }

    /**
     * The URI of the same server under another name, which a client reports in its cluster settings.
     */
    private static String otherHost(String uri) {
        String host = new ConnectionString(uri).getHosts().get(0);
        String name = host.substring(0, host.lastIndexOf(':'));
        assumeTrue(name.equals("localhost") || name.equals("127.0.0.1"), "the server is reachable under another name");
        return uri.replace(host, (name.equals("localhost") ? "127.0.0.1" : "localhost") + host.substring(host.lastIndexOf(':')));
    }

    private static List<String> hosts(com.mongodb.reactivestreams.client.MongoClient client) {
        return client.getClusterDescription().getClusterSettings().getHosts().stream().map(address -> address.getHost() + ':' + address.getPort()).toList();
    }

    private static void ping(com.mongodb.reactivestreams.client.MongoClient client) {
        Mono.from(client.getDatabase("admin").runCommand(new Document("ping", 1))).block();
    }

    private static List<RetainedMongoClient> retained(ApplicationContext context) {
        List<RetainedMongoClient> beans = new ArrayList<>();
        for (BeanRegistration<RetainedMongoClient> registration : context.getActiveBeanRegistrations(RetainedMongoClient.class)) {
            beans.add(registration.bean());
        }
        return beans;
    }

    static final class CountingListener implements CommandListener {
        final AtomicInteger started = new AtomicInteger();

        @Override
        public void commandStarted(CommandStartedEvent event) {
            started.incrementAndGet();
        }
    }
}
