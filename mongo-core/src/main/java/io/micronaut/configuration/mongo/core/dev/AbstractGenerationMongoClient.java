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

import com.mongodb.MongoDriverInformation;
import com.mongodb.ReadConcern;
import com.mongodb.ReadPreference;
import com.mongodb.WriteConcern;
import com.mongodb.connection.ClusterDescription;
import io.micronaut.core.annotation.Internal;
import org.bson.codecs.configuration.CodecRegistry;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * What the synchronous and the reactive {@link GenerationMongoClient} have in common, as neither driver shares a
 * client type with the other: the codecs the generation asked for, the closing of a client of its own, the cluster
 * description and the metadata of the driver client, and the settings, the derived clusters and the databases of the
 * cluster the operations run on.
 *
 * <p>The settings are those the driver fixes when it creates the cluster.</p>
 *
 * @param <K> The cluster type of the driver
 * @param <D> The database type of the driver
 * @author graemerocher
 * @since 6.3.0
 */
@Internal
public abstract non-sealed class AbstractGenerationMongoClient<K, D> implements GenerationMongoClient {

    private final GenerationCodecRegistry codecs;
    private final @Nullable Runnable close;
    private final Supplier<ClusterDescription> clusterDescription;
    private final Consumer<MongoDriverInformation> metadata;
    private final OperationSettings settings;
    private final ClusterOperations<K, D> operations;

    /**
     * @param codecs The codec registry of the generation
     * @param close Closes the driver client when the generation owns it, or {@code null} when the client is retained
     * @param clusterDescription The cluster description of the driver client
     * @param metadata Appends metadata to the driver client
     * @param settings The settings of the cluster the operations run on
     * @param operations The operations of that cluster that derive a cluster or a database from it
     */
    protected AbstractGenerationMongoClient(GenerationCodecRegistry codecs,
                                            @Nullable Runnable close,
                                            Supplier<ClusterDescription> clusterDescription,
                                            Consumer<MongoDriverInformation> metadata,
                                            OperationSettings settings,
                                            ClusterOperations<K, D> operations) {
        this.codecs = codecs;
        this.close = close;
        this.clusterDescription = clusterDescription;
        this.metadata = metadata;
        this.settings = settings;
        this.operations = operations;
    }

    @Override
    public final boolean isCodecRequested(String className) {
        return codecs.isRequested(className);
    }

    /**
     * Closes the driver client if the generation owns it, and leaves a retained one open.
     */
    public void close() {
        if (close != null) {
            close.run();
        }
    }

    /**
     * @return The cluster description of the driver client
     */
    public ClusterDescription getClusterDescription() {
        return clusterDescription.get();
    }

    /**
     * @param mongoDriverInformation The metadata to append to the driver client
     */
    public void appendMetadata(MongoDriverInformation mongoDriverInformation) {
        metadata.accept(mongoDriverInformation);
    }

    /**
     * @return The codec registry of the cluster the operations run on
     */
    public CodecRegistry getCodecRegistry() {
        return settings.codecRegistry();
    }

    /**
     * @return The read preference of the cluster the operations run on
     */
    public ReadPreference getReadPreference() {
        return settings.readPreference();
    }

    /**
     * @return The write concern of the cluster the operations run on
     */
    public WriteConcern getWriteConcern() {
        return settings.writeConcern();
    }

    /**
     * @return The read concern of the cluster the operations run on
     */
    public ReadConcern getReadConcern() {
        return settings.readConcern();
    }

    /**
     * @param timeUnit The unit of the result
     * @return The timeout of the cluster the operations run on, or {@code null} if it has none
     */
    public @Nullable Long getTimeout(TimeUnit timeUnit) {
        Long timeoutMillis = settings.timeoutMillis();
        return timeoutMillis == null ? null : timeUnit.convert(timeoutMillis, TimeUnit.MILLISECONDS);
    }

    /**
     * @param codecRegistry The codec registry
     * @return A cluster of the one the operations run on, with the codec registry
     */
    public K withCodecRegistry(CodecRegistry codecRegistry) {
        return operations.withCodecRegistry().apply(codecRegistry);
    }

    /**
     * @param readPreference The read preference
     * @return A cluster of the one the operations run on, with the read preference
     */
    public K withReadPreference(ReadPreference readPreference) {
        return operations.withReadPreference().apply(readPreference);
    }

    /**
     * @param writeConcern The write concern
     * @return A cluster of the one the operations run on, with the write concern
     */
    public K withWriteConcern(WriteConcern writeConcern) {
        return operations.withWriteConcern().apply(writeConcern);
    }

    /**
     * @param readConcern The read concern
     * @return A cluster of the one the operations run on, with the read concern
     */
    public K withReadConcern(ReadConcern readConcern) {
        return operations.withReadConcern().apply(readConcern);
    }

    /**
     * @param timeout The timeout
     * @param timeUnit The unit of the timeout
     * @return A cluster of the one the operations run on, with the timeout
     */
    public K withTimeout(long timeout, TimeUnit timeUnit) {
        return operations.withTimeout().apply(timeout, timeUnit);
    }

    /**
     * @param databaseName The name of a database
     * @return The database, on the cluster the operations run on
     */
    public D getDatabase(String databaseName) {
        return operations.database().apply(databaseName);
    }

    /**
     * The settings of a cluster, which the driver fixes when it creates it.
     *
     * @param codecRegistry The codec registry
     * @param readPreference The read preference
     * @param writeConcern The write concern
     * @param readConcern The read concern
     * @param timeoutMillis The timeout in milliseconds, or {@code null} if it has none
     */
    public record OperationSettings(CodecRegistry codecRegistry,
                                    ReadPreference readPreference,
                                    WriteConcern writeConcern,
                                    ReadConcern readConcern,
                                    @Nullable Long timeoutMillis) {
    }

    /**
     * The operations of a cluster that derive a cluster or a database from it.
     *
     * @param withCodecRegistry Derives a cluster with a codec registry
     * @param withReadPreference Derives a cluster with a read preference
     * @param withWriteConcern Derives a cluster with a write concern
     * @param withReadConcern Derives a cluster with a read concern
     * @param withTimeout Derives a cluster with a timeout
     * @param database Gets a database by name
     * @param <K> The cluster type of the driver
     * @param <D> The database type of the driver
     */
    public record ClusterOperations<K, D>(Function<CodecRegistry, K> withCodecRegistry,
                                          Function<ReadPreference, K> withReadPreference,
                                          Function<WriteConcern, K> withWriteConcern,
                                          Function<ReadConcern, K> withReadConcern,
                                          BiFunction<Long, TimeUnit, K> withTimeout,
                                          Function<String, D> database) {
    }
}
