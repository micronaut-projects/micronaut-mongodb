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
package io.micronaut.configuration.mongo.core.dev;

import com.mongodb.MongoClientSettings;
import com.mongodb.event.CommandListener;
import com.mongodb.event.ConnectionPoolListener;
import io.micronaut.configuration.mongo.core.AbstractMongoConfiguration;
import io.micronaut.configuration.mongo.core.CodecRegistryBuilder;
import io.micronaut.configuration.mongo.core.DefaultCodecRegistryBuilder;
import io.micronaut.configuration.mongo.core.MongoClientSettingsBuilderCustomizer;
import io.micronaut.configuration.mongo.core.MongoSettings;
import io.micronaut.context.BeanContext;
import io.micronaut.context.BeanRegistration;
import io.micronaut.context.RuntimeBeanDefinition;
import io.micronaut.context.Qualifier;
import io.micronaut.context.WatchableBeanContext;
import io.micronaut.context.annotation.Context;
import io.micronaut.context.env.DevelopmentActive;
import io.micronaut.context.reload.ClassChange;
import io.micronaut.context.reload.ClassChangeEvent;
import io.micronaut.context.reload.ReloadStrategy;
import io.micronaut.context.watch.BeanDefinitionChange;
import io.micronaut.context.watch.BeanDefinitionWatcher;
import io.micronaut.context.watch.ClassChangeWatcher;
import io.micronaut.context.watch.ConfigurationChange;
import io.micronaut.context.watch.ReloadingConfigurationWatcher;
import io.micronaut.core.annotation.Internal;
import io.micronaut.core.order.Ordered;
import io.micronaut.inject.BeanDefinition;
import io.micronaut.inject.BeanType;
import org.bson.codecs.Codec;
import org.bson.codecs.configuration.CodecProvider;
import org.bson.codecs.configuration.CodecRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Keeps the MongoDB clients in step with the code and the configuration in development mode. It exists only in
 * development mode, so nothing of it is on the path of an operation.
 *
 * <ul>
 *     <li>A class change applied in place that touches a class a codec may have been built from, a class that is not
 *     a bean, such as a document class, or a codec, or that retires a classloader, recreates the client beans of the
 *     generation, the {@link GenerationMongoClient}s, and the default {@link MongoClientSettings}: they build their
 *     codec registry again, and the beans that received them are recreated on top of them. The
 *     {@link RetainedMongoClient}s, which hold no codec of the application, stay as they are. When a classloader was
 *     retired, the codec registry builders that are singletons and the configurations whose builder may cache classes
 *     of it are recreated too, with what was built from them: those holding a builder other than
 *     {@link DefaultCodecRegistryBuilder}, and those with packages and without Micronaut Serialization, whose
 *     discriminator classes it caches.</li>
 *     <li>A codec, codec registry, codec registry builder, command or connection pool listener or settings
 *     customizer definition registered or removed recreates the MongoDB configurations, which received them, and so
 *     everything built from them. The retained clients are built from configurations of their own, which receive
 *     none of these, and stay as they are.</li>
 *     <li>A change under {@code mongodb} applied in place recreates the retained clients, the clients of the
 *     generation, those over a retained client and those a generation creates and owns, and the default
 *     {@link MongoClientSettings}, from the rebound configuration. When one of them stays live with the previous
 *     values, as in a context that does not track bean dependencies or for settings the application registered at
 *     runtime, which the context cannot create anew, the change requires a restart. A change that
 *     restarts the application releases the retained clients, as {@code @Retain} declares.</li>
 * </ul>
 *
 * <p>A change that restarts the application is ignored: the next context builds its codecs from its own classes. Each
 * bean is recreated through {@link WatchableBeanContext#recreate(Object)}; a context that does not track bean
 * dependencies recreates nothing. The watches run after those of other modules, so that a serializer registry another
 * module recreates for the same change is in place before the codecs are built again. The reloader holds the context
 * only, never a MongoDB bean.</p>
 *
 * @author graemerocher
 * @since 6.3.0
 */
@Internal
@Context
@DevelopmentActive
final class DevelopmentMongoReloader {

    private static final Logger LOG = LoggerFactory.getLogger(DevelopmentMongoReloader.class);

    /**
     * The types of a class whose change makes the codec registries stale whether or not it is a bean.
     */
    private static final List<Class<?>> CODEC_TYPES = List.of(Codec.class, CodecProvider.class, CodecRegistry.class, CodecRegistryBuilder.class);

    /**
     * The types of the beans the configurations receive.
     */
    private static final List<Class<?>> CONTRIBUTION_TYPES = List.of(
        Codec.class,
        CodecRegistry.class,
        CodecRegistryBuilder.class,
        CommandListener.class,
        ConnectionPoolListener.class,
        MongoClientSettingsBuilderCustomizer.class
    );

    private final BeanContext beanContext;

    /**
     * @param beanContext The context, watched when it can be
     */
    DevelopmentMongoReloader(BeanContext beanContext) {
        this.beanContext = beanContext;
        if (beanContext instanceof WatchableBeanContext watchable) {
            watchable.configuration(MongoSettings.PREFIX).watchReloading(new ConfigurationChangeWatcher());
            watchable.definitions().qualifier(new ContributionQualifier()).watch(new ContributionDefinitionsWatcher());
            watchable.classChanges().watch(new ClassWatcher());
        }
    }

    private void onClassChange(ClassChangeEvent change) {
        if (change.strategy() == ReloadStrategy.RESTART) {
            // the next context builds its codecs from its own classes
            return;
        }
        if (!change.retiredLoaders().isEmpty()) {
            // the codec registry builder of a configuration may cache classes of the retired loader: such a
            // configuration is recreated, with what was built from it
            recreateCodecCaches();
            recreate(List.of(MongoClientSettings.class, GenerationMongoClient.class), "a reload retired a classloader");
            return;
        }
        for (ClassChange classChange : change.changes()) {
            if (classChange.kind() != ClassChange.Kind.ADDED && mayBeEncoded(classChange.className(), change.newLoader())) {
                recreate(List.of(MongoClientSettings.class, GenerationMongoClient.class), classChange.className() + " changed");
                return;
            }
        }
    }

    /**
     * Whether a codec of a registry may have been built from the class: a codec type, a class a client of the
     * generation asked a codec for, a bean class included, or a class of no bean the context holds, such as a
     * document class a POJO or a Micronaut Serialization codec may encode. A bean that changes is otherwise recreated
     * by the context, with the beans that received it. The class is redefined in place, as no classloader is
     * retired, so it is the one the definitions of the context name. A superclass or an interface of a bean, a bean a
     * factory method produces, and a singleton the application registered at runtime are not beans the context
     * recreates for a change of the class, so the lookup matches the definitions the class itself declares only.
     */
    private boolean mayBeEncoded(String className, ClassLoader loader) {
        Class<?> type;
        try {
            type = Class.forName(className, false, loader);
        } catch (ClassNotFoundException | LinkageError e) {
            // removed, or not loadable on its own: a codec may have been built from what it was
            return true;
        }
        for (Class<?> codecType : CODEC_TYPES) {
            if (codecType.isAssignableFrom(type)) {
                return true;
            }
        }
        return isCodecRequested(className) || !isBean(type);
    }

    private <T> boolean isBean(Class<T> type) {
        return beanContext.containsBean(type, new ExactBeanType<>(type));
    }

    private boolean isCodecRequested(String className) {
        for (BeanRegistration<GenerationMongoClient> registration : beanContext.getActiveBeanRegistrations(GenerationMongoClient.class)) {
            if (registration.bean().isCodecRequested(className)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Recreates the codec registry builders, and the configurations holding one, that may cache classes of a retired
     * loader. A builder that is a singleton is recreated itself, with the configurations that received it, which
     * would otherwise receive the same instance again. The retained clients, built from configurations of their own,
     * stay either way.
     *
     * <p>One the context cannot create anew, such as a builder registered at runtime, keeps what it cached until the
     * application restarts, which a watcher of class changes has no way to ask for: a warning says so. The
     * development runtime of Micronaut retires a classloader only when it restarts the application.</p>
     */
    private void recreateCodecCaches() {
        if (!(beanContext instanceof WatchableBeanContext context)) {
            return;
        }
        // taken first, the builders before the configurations: recreating a builder destroys those that received it
        List<Object> beans = new ArrayList<>();
        boolean recreatable = collect(List.of(CodecRegistryBuilder.class), beans, "a reload retired a classloader");
        for (BeanRegistration<AbstractMongoConfiguration> registration : beanContext.getActiveBeanRegistrations(AbstractMongoConfiguration.class)) {
            AbstractMongoConfiguration configuration = registration.bean();
            if (isOfGeneration(configuration) && mayCacheClasses(configuration)) {
                add(beans, configuration);
            }
        }
        if (!beans.isEmpty()) {
            LOG.debug("Recreating the MongoDB codec registry builders and configurations that may cache classes: a reload retired a classloader");
        }
        if (!recreateAll(context, beans) || !recreatable) {
            LOG.warn("A MongoDB codec registry builder or configuration could not be created again after a reload retired a classloader, and may keep codecs of the previous classes: restart the application");
        }
    }

    /**
     * Whether the codec registry builder the configuration holds may cache classes of the application. Only
     * {@link DefaultCodecRegistryBuilder} is known to cache nothing but the discriminator classes of the packages of
     * a configuration without Micronaut Serialization. Any other builder, whether it is a bean or the application set
     * it on the configuration, may cache any class.
     */
    private static boolean mayCacheClasses(AbstractMongoConfiguration configuration) {
        return !(configuration.getCodecRegistryBuilder() instanceof DefaultCodecRegistryBuilder)
            || !configuration.isUseSerde() && !configuration.getPackageNames().isEmpty();
    }

    /**
     * Recreates the singletons of the types the context has created, and the beans that received them.
     *
     * @param types The types
     * @param reason Why, for the log
     * @return Whether none of them is still live as it was: each was recreated, or destroyed with one recreated before
     * it. A singleton registered at runtime cannot be created anew, and may have been built from the values that
     * changed, so it is left as it is and the result is false
     */
    private boolean recreate(List<Class<?>> types, String reason) {
        if (!(beanContext instanceof WatchableBeanContext context)) {
            return false;
        }
        // taken first: recreating one destroys the beans that received it, as the graph records them
        List<Object> beans = new ArrayList<>();
        boolean refreshed = collect(types, beans, reason);
        if (beans.isEmpty()) {
            return refreshed;
        }
        LOG.debug("Recreating the MongoDB beans {}: {}", types, reason);
        return recreateAll(context, beans) && refreshed;
    }

    /**
     * @param context The context
     * @param beans The beans to recreate, in order
     * @return Whether none of them is still live as it was
     */
    private boolean recreateAll(WatchableBeanContext context, List<Object> beans) {
        boolean refreshed = true;
        for (Object bean : beans) {
            // false for a bean destroyed with one recreated before it, and for all of them in a context that does
            // not track bean dependencies, which leaves them live
            if (!context.recreate(bean) && beanContext.findBeanRegistration(bean).isPresent()) {
                refreshed = false;
            }
        }
        return refreshed;
    }

    /**
     * Collects the singletons of the types the context has created that a recreation can create anew.
     *
     * @param types The types
     * @param beans Receives the beans to recreate
     * @param reason Why, for the log
     * @return Whether none of them is a singleton registered at runtime, which cannot be created anew
     */
    private boolean collect(List<Class<?>> types, List<Object> beans, String reason) {
        boolean recreatable = true;
        for (Class<?> type : types) {
            for (BeanRegistration<?> registration : beanContext.getActiveBeanRegistrations(type)) {
                if (!isOfGeneration(registration.bean())) {
                    continue;
                }
                if (isRegisteredAtRuntime(registration)) {
                    LOG.debug("The MongoDB bean {} was registered at runtime and cannot be created again: {}", registration.getBeanDefinition(), reason);
                    recreatable = false;
                } else {
                    add(beans, registration.bean());
                }
            }
        }
        return recreatable;
    }

    /**
     * Whether the bean is not the configuration of a retained client, which receives no codec, listener or customizer
     * and builds settings with the default codec registry of the driver: recreating it would release the retained
     * client, which nothing of the generation is in.
     */
    private static boolean isOfGeneration(Object bean) {
        return !(bean instanceof AbstractRetainedMongoConfiguration);
    }

    /**
     * Whether the bean is a singleton the application registered at runtime, such as its own
     * {@link MongoClientSettings}: the context cannot create it anew, though its supplier may have read the values
     * that changed.
     */
    private static boolean isRegisteredAtRuntime(BeanRegistration<?> registration) {
        return registration.getBeanDefinition() instanceof RuntimeBeanDefinition<?>;
    }

    private static void add(List<Object> beans, Object bean) {
        for (Object taken : beans) {
            if (taken == bean) {
                return;
            }
        }
        beans.add(bean);
    }

    private static boolean isContribution(BeanType<?> candidate) {
        Class<?> beanType = candidate.getBeanType();
        for (Class<?> type : CONTRIBUTION_TYPES) {
            if (type.isAssignableFrom(beanType)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Recreates the clients and the default settings from the configuration rebound in place: the retained clients,
     * and the clients of the generation, those over a retained client and those that own a driver client of their own,
     * which a listener or a customizer keeps from being retained. A change that leaves one of them live with the
     * previous values requires a restart.
     */
    private final class ConfigurationChangeWatcher implements ReloadingConfigurationWatcher, Ordered {
        @Override
        public Outcome onChange(ConfigurationChange change) {
            if (change.initial()) {
                return Outcome.IGNORED;
            }
            boolean refreshed = recreate(List.of(RetainedMongoClient.class, MongoClientSettings.class, GenerationMongoClient.class),
                "the configuration under " + MongoSettings.PREFIX + " changed");
            return refreshed ? Outcome.APPLIED : Outcome.REQUIRES_RESTART;
        }

        @Override
        public int getOrder() {
            return Ordered.LOWEST_PRECEDENCE;
        }
    }

    /**
     * Selects the beans the configurations receive: codecs, codec registries and their builder, listeners and settings
     * customizers.
     */
    private static final class ContributionQualifier implements Qualifier<Object> {
        @Override
        public <B extends BeanType<Object>> Stream<B> reduce(Class<Object> beanType, Stream<B> candidates) {
            return candidates.filter(DevelopmentMongoReloader::isContribution);
        }

        @Override
        public boolean doesQualify(Class<Object> beanType, BeanType<Object> candidate) {
            return isContribution(candidate);
        }

        @Override
        public String toString() {
            return "codecs, listeners and settings customizers";
        }
    }

    /**
     * Selects the beans the type itself declares, or a proxy generated for it: not those of a subtype, of a factory
     * method that produces the type, or registered at runtime, which declare none. A record, so that the lookups of
     * the context cache one entry per type.
     *
     * @param type The type
     * @param <T> The type
     */
    private record ExactBeanType<T>(Class<T> type) implements Qualifier<T> {
        @Override
        public <B extends BeanType<T>> Stream<B> reduce(Class<T> beanType, Stream<B> candidates) {
            return candidates.filter(this::isOfType);
        }

        @Override
        public boolean doesQualify(Class<T> beanType, BeanType<T> candidate) {
            return isOfType(candidate);
        }

        private boolean isOfType(BeanType<T> candidate) {
            if (!(candidate instanceof BeanDefinition<T> definition)) {
                return false;
            }
            Class<?> declaringType = definition.getDeclaringType().orElse(null);
            return declaringType == type
                || declaringType != null && declaringType.getSuperclass() == type && declaringType.getSimpleName().startsWith("$");
        }
    }

    /**
     * Recreates the configurations when a bean they receive is registered or removed. The first batch is what they
     * received.
     */
    private final class ContributionDefinitionsWatcher implements BeanDefinitionWatcher<Object>, Ordered {
        @Override
        public void onChange(BeanDefinitionChange<Object> change) {
            if (!change.initial() && (!change.added().isEmpty() || !change.removed().isEmpty())) {
                recreate(List.of(AbstractMongoConfiguration.class), "codec, listener or customizer definitions changed");
            }
        }

        @Override
        public int getOrder() {
            return Ordered.LOWEST_PRECEDENCE;
        }
    }

    /**
     * Follows a class change applied in place.
     */
    private final class ClassWatcher implements ClassChangeWatcher, Ordered {
        @Override
        public void onChange(ClassChangeEvent change) {
            onClassChange(change);
        }

        @Override
        public int getOrder() {
            return Ordered.LOWEST_PRECEDENCE;
        }
    }
}
