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
import io.micronaut.configuration.mongo.core.AbstractMongoConfiguration;
import io.micronaut.configuration.mongo.core.MongoClientSettingsBuilderCustomizer;
import io.micronaut.configuration.mongo.core.MongoSettings;
import io.micronaut.configuration.mongo.core.NamedMongoConfiguration;
import io.micronaut.context.BeanContext;
import io.micronaut.core.annotation.Internal;
import io.micronaut.inject.qualifiers.Qualifiers;
import org.bson.codecs.configuration.CodecRegistries;
import org.bson.codecs.configuration.CodecRegistry;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Objects;

/**
 * Decides whether development mode retains a MongoDB client, and builds the settings of a retained one.
 *
 * <p>A retained client outlives the generation that created it, so it must hold nothing of it. Its codec registry is
 * the default one of the driver: the codecs a generation builds from the application, a POJO or a Micronaut
 * Serialization codec of an application class, the codecs and registries the application declares as beans, are
 * applied by the generation to the operations it runs, with {@code MongoCluster#withCodecRegistry}. The command and
 * connection pool listeners and the settings customizers are beans the driver keeps and calls on every operation, and
 * a customizer can put anything in the settings: a client they apply to is not retained, but created by each
 * generation, as outside development mode.</p>
 *
 * @author graemerocher
 * @since 6.3.0
 */
@Internal
public final class DevelopmentMongoSettings {

    private static final Logger LOG = LoggerFactory.getLogger(DevelopmentMongoSettings.class);

    private DevelopmentMongoSettings() {
    }

    /**
     * Whether a client of the configuration can be retained across a restart: no command listener, connection pool
     * listener or settings customizer applies to it.
     *
     * @param configuration The configuration
     * @param customizers The settings customizers, which the configuration received too
     * @return Whether the client can be retained
     */
    public static boolean isRetainable(AbstractMongoConfiguration configuration, List<MongoClientSettingsBuilderCustomizer> customizers) {
        return isRetainable(configuration, customizers, true);
    }

    /**
     * Whether a client of the configuration can be retained across a restart: its settings are those the configuration
     * builds, and no command listener, connection pool listener or settings customizer applies to it.
     *
     * @param configuration The configuration
     * @param customizers The settings customizers, which the configuration received too
     * @param configured Whether the client is created with the settings the configuration builds, rather than with a
     * {@code MongoClientSettings} bean of the application, which a retained client would not follow
     * @return Whether the client can be retained
     */
    public static boolean isRetainable(AbstractMongoConfiguration configuration,
                                       List<MongoClientSettingsBuilderCustomizer> customizers,
                                       boolean configured) {
        String server = serverName(configuration);
        if (!configured) {
            LOG.info("The MongoDB client [{}] is created again on each development restart, rather than retained: the application declares the MongoClientSettings it is created with", server);
            return false;
        }
        if (configuration.getCommandListeners().isEmpty()
            && configuration.getConnectionPoolListeners().isEmpty()
            && customizers.isEmpty()) {
            return true;
        }
        LOG.info("The MongoDB client [{}] is created again on each development restart, rather than retained: command listeners, connection pool listeners or settings customizers apply to it, which the driver would keep", server);
        return false;
    }

    /**
     * Whether a client of the configuration can run on the retained client of its server: it can be retained, and the
     * retained configuration of the server reproduces the settings the client is created with.
     *
     * @param configuration The configuration
     * @param settings The settings the client is created with
     * @param customizers The settings customizers, which the configuration received too
     * @param configured Whether the settings are those the configuration builds, rather than a
     * {@code MongoClientSettings} bean of the application, which a retained client would not follow
     * @param beanContext The context, which holds the retained configuration of the server if there is one
     * @return Whether the client can run on the retained client
     */
    public static boolean isRetainable(AbstractMongoConfiguration configuration,
                                       MongoClientSettings settings,
                                       List<MongoClientSettingsBuilderCustomizer> customizers,
                                       boolean configured,
                                       BeanContext beanContext) {
        return isRetainable(configuration, customizers, configured)
            && isReproducedBy(configuration, settings, retainedConfiguration(configuration, beanContext));
    }

    /**
     * Whether a client retained from the retained configuration connects as a client of the configuration of the
     * generation would: the retained configuration is bound from the values under {@code mongodb}, while the
     * application can supply the configuration of the generation itself, without those values or with settings of
     * its own, and a {@code BeanCreatedEventListener} can change the settings built from it.
     *
     * @param configuration The configuration of the generation
     * @param settings The settings the client of the generation is created with
     * @param retained The retained configuration of the same server, if there is one
     * @return Whether a client retained from it has those settings, but for the codec registry
     */
    public static boolean isReproducedBy(AbstractMongoConfiguration configuration,
                                         MongoClientSettings settings,
                                         @Nullable AbstractRetainedMongoConfiguration retained) {
        if (retained != null) {
            MongoClientSettings expected = retainedSettings(retained);
            MongoClientSettings actual = retainedSettings(settings);
            // the settings do not compare their observability settings
            if (expected.equals(actual) && Objects.equals(expected.getObservabilitySettings(), actual.getObservabilitySettings())) {
                return true;
            }
        }
        LOG.info("The MongoDB client [{}] is created again on each development restart, rather than retained: its settings are not those the values under {} build",
            serverName(configuration), MongoSettings.PREFIX);
        return false;
    }

    /**
     * The settings of a retained client: those of the configuration, with the default codec registry of the driver.
     *
     * @param configuration The configuration, a {@link RetainedDefaultMongoConfiguration} or a {@link RetainedNamedMongoConfiguration}
     * @return The settings, which hold nothing of the generation
     */
    public static MongoClientSettings retainedSettings(AbstractMongoConfiguration configuration) {
        return retainedSettings(configuration.buildSettings());
    }

    /**
     * The codec registry a generation runs the operations of a retained client with: its own, with the UUID
     * representation of its settings, which the driver applies to the registry of a client only as it creates it.
     *
     * @param codecRegistry The codec registry of the generation
     * @param settings The settings of the generation
     * @return The registry
     */
    public static CodecRegistry clusterCodecRegistry(GenerationCodecRegistry codecRegistry, MongoClientSettings settings) {
        return CodecRegistries.withUuidRepresentation(codecRegistry, settings.getUuidRepresentation());
    }

    /**
     * The settings of a client a generation creates and owns, with its codec registry recorded.
     *
     * @param settings The settings
     * @param codecRegistry The registry of the generation, over the one of the settings
     * @return The settings with that registry
     */
    public static MongoClientSettings ownedSettings(MongoClientSettings settings, GenerationCodecRegistry codecRegistry) {
        return MongoClientSettings.builder(settings).codecRegistry(codecRegistry).build();
    }

    private static @Nullable AbstractRetainedMongoConfiguration retainedConfiguration(AbstractMongoConfiguration configuration, BeanContext beanContext) {
        if (configuration instanceof NamedMongoConfiguration named) {
            return beanContext.findBean(RetainedNamedMongoConfiguration.class, Qualifiers.byName(named.getServerName())).orElse(null);
        }
        return beanContext.findBean(RetainedDefaultMongoConfiguration.class).orElse(null);
    }

    private static MongoClientSettings retainedSettings(MongoClientSettings settings) {
        return MongoClientSettings.builder(settings)
            .codecRegistry(MongoClientSettings.getDefaultCodecRegistry())
            .build();
    }

    private static String serverName(AbstractMongoConfiguration configuration) {
        return configuration instanceof NamedMongoConfiguration named ? named.getServerName() : "default";
    }
}
