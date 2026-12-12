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
import com.mongodb.connection.ClusterSettings;
import com.mongodb.connection.ConnectionPoolSettings;
import com.mongodb.connection.ServerSettings;
import com.mongodb.connection.SocketSettings;
import com.mongodb.connection.SslSettings;
import io.micronaut.configuration.mongo.core.AbstractMongoConfiguration;
import io.micronaut.context.annotation.ConfigurationBuilder;
import io.micronaut.core.annotation.Internal;
import io.micronaut.runtime.ApplicationConfiguration;

/**
 * The settings builders a configuration of a retained driver client binds, under the same names as those of the
 * configuration of the generation, and the default codec registry of the driver the client is built with.
 *
 * @author graemerocher
 * @since 6.3.0
 */
@Internal
public abstract class AbstractRetainedMongoConfiguration extends AbstractMongoConfiguration {

    @ConfigurationBuilder(prefixes = "")
    MongoClientSettings.Builder clientSettings = MongoClientSettings.builder();

    @ConfigurationBuilder(prefixes = "", configurationPrefix = "cluster")
    ClusterSettings.Builder clusterSettings = ClusterSettings.builder();

    @ConfigurationBuilder(prefixes = "", configurationPrefix = "server")
    ServerSettings.Builder serverSettings = ServerSettings.builder();

    @ConfigurationBuilder(prefixes = "", configurationPrefix = "connection-pool")
    ConnectionPoolSettings.Builder poolSettings = ConnectionPoolSettings.builder();

    @ConfigurationBuilder(prefixes = "", configurationPrefix = "socket")
    SocketSettings.Builder socketSettings = SocketSettings.builder();

    @ConfigurationBuilder(prefixes = "", configurationPrefix = "ssl")
    SslSettings.Builder sslSettings = SslSettings.builder();

    /**
     * @param applicationConfiguration The application configuration, which names the client
     */
    AbstractRetainedMongoConfiguration(ApplicationConfiguration applicationConfiguration) {
        super(applicationConfiguration);
        setCodecRegistryBuilder(configuration -> MongoClientSettings.getDefaultCodecRegistry());
    }

    @Override
    public final MongoClientSettings.Builder getClientSettings() {
        return clientSettings;
    }

    @Override
    public final ClusterSettings.Builder getClusterSettings() {
        return clusterSettings;
    }

    @Override
    public final ServerSettings.Builder getServerSettings() {
        return serverSettings;
    }

    @Override
    public final ConnectionPoolSettings.Builder getPoolSettings() {
        return poolSettings;
    }

    @Override
    public final SocketSettings.Builder getSocketSettings() {
        return socketSettings;
    }

    @Override
    public final SslSettings.Builder getSslSettings() {
        return sslSettings;
    }
}
