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

import com.mongodb.ClientSessionOptions;
import com.mongodb.client.model.bulk.ClientBulkWriteOptions;
import com.mongodb.client.model.bulk.ClientBulkWriteResult;
import com.mongodb.client.model.bulk.ClientNamespacedWriteModel;
import com.mongodb.reactivestreams.client.ChangeStreamPublisher;
import com.mongodb.reactivestreams.client.ClientSession;
import com.mongodb.reactivestreams.client.ListDatabasesPublisher;
import com.mongodb.reactivestreams.client.MongoClient;
import com.mongodb.reactivestreams.client.MongoCluster;
import com.mongodb.reactivestreams.client.MongoDatabase;
import io.micronaut.core.annotation.Internal;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.reactivestreams.Publisher;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The reactive driver client of a generation in development mode, which the reactive and the coroutine modules both
 * use, as the coroutine client wraps a reactive driver client. Over a retained client, it runs the operations on the
 * cluster of that client with the codec registry of the generation, so that the retained client holds no codec of the
 * application, and closing it leaves the retained client open. Over a client of its own, which development mode does
 * not retain, it runs them on that client and closes it.
 *
 * <p>Only a module that has the reactive driver loads this class.</p>
 *
 * @author graemerocher
 * @since 6.3.0
 */
@Internal
public abstract class AbstractReactiveGenerationMongoClient extends AbstractGenerationMongoClient<MongoCluster, MongoDatabase> implements MongoClient {

    private final MongoCluster cluster;

    /**
     * @param client The driver client: a retained one, or one of the generation
     * @param cluster The cluster the operations run on: the retained client with the codec registry of the generation,
     * or the client of the generation
     * @param owned Whether the generation owns the client, which closing this one closes
     * @param codecs The codec registry of the generation
     */
    protected AbstractReactiveGenerationMongoClient(MongoClient client, MongoCluster cluster, boolean owned, GenerationCodecRegistry codecs) {
        super(codecs, owned ? client::close : null, client::getClusterDescription, client::appendMetadata,
            new OperationSettings(cluster.getCodecRegistry(), cluster.getReadPreference(), cluster.getWriteConcern(),
                cluster.getReadConcern(), cluster.getTimeout(TimeUnit.MILLISECONDS)),
            new ClusterOperations<>(cluster::withCodecRegistry, cluster::withReadPreference, cluster::withWriteConcern,
                cluster::withReadConcern, cluster::withTimeout, cluster::getDatabase));
        this.cluster = cluster;
    }

    @Override
    public Publisher<ClientSession> startSession() {
        return cluster.startSession();
    }

    @Override
    public Publisher<ClientSession> startSession(ClientSessionOptions options) {
        return cluster.startSession(options);
    }

    @Override
    public Publisher<String> listDatabaseNames() {
        return cluster.listDatabaseNames();
    }

    @Override
    public Publisher<String> listDatabaseNames(ClientSession clientSession) {
        return cluster.listDatabaseNames(clientSession);
    }

    @Override
    public ListDatabasesPublisher<Document> listDatabases() {
        return cluster.listDatabases();
    }

    @Override
    public ListDatabasesPublisher<Document> listDatabases(ClientSession clientSession) {
        return cluster.listDatabases(clientSession);
    }

    @Override
    public <TResult> ListDatabasesPublisher<TResult> listDatabases(Class<TResult> resultClass) {
        return cluster.listDatabases(resultClass);
    }

    @Override
    public <TResult> ListDatabasesPublisher<TResult> listDatabases(ClientSession clientSession, Class<TResult> resultClass) {
        return cluster.listDatabases(clientSession, resultClass);
    }

    @Override
    public ChangeStreamPublisher<Document> watch() {
        return cluster.watch();
    }

    @Override
    public <TResult> ChangeStreamPublisher<TResult> watch(Class<TResult> resultClass) {
        return cluster.watch(resultClass);
    }

    @Override
    public ChangeStreamPublisher<Document> watch(List<? extends Bson> pipeline) {
        return cluster.watch(pipeline);
    }

    @Override
    public <TResult> ChangeStreamPublisher<TResult> watch(List<? extends Bson> pipeline, Class<TResult> resultClass) {
        return cluster.watch(pipeline, resultClass);
    }

    @Override
    public ChangeStreamPublisher<Document> watch(ClientSession clientSession) {
        return cluster.watch(clientSession);
    }

    @Override
    public <TResult> ChangeStreamPublisher<TResult> watch(ClientSession clientSession, Class<TResult> resultClass) {
        return cluster.watch(clientSession, resultClass);
    }

    @Override
    public ChangeStreamPublisher<Document> watch(ClientSession clientSession, List<? extends Bson> pipeline) {
        return cluster.watch(clientSession, pipeline);
    }

    @Override
    public <TResult> ChangeStreamPublisher<TResult> watch(ClientSession clientSession, List<? extends Bson> pipeline, Class<TResult> resultClass) {
        return cluster.watch(clientSession, pipeline, resultClass);
    }

    @Override
    public Publisher<ClientBulkWriteResult> bulkWrite(List<? extends ClientNamespacedWriteModel> models) {
        return cluster.bulkWrite(models);
    }

    @Override
    public Publisher<ClientBulkWriteResult> bulkWrite(List<? extends ClientNamespacedWriteModel> models, ClientBulkWriteOptions options) {
        return cluster.bulkWrite(models, options);
    }

    @Override
    public Publisher<ClientBulkWriteResult> bulkWrite(ClientSession clientSession, List<? extends ClientNamespacedWriteModel> models) {
        return cluster.bulkWrite(clientSession, models);
    }

    @Override
    public Publisher<ClientBulkWriteResult> bulkWrite(ClientSession clientSession, List<? extends ClientNamespacedWriteModel> models, ClientBulkWriteOptions options) {
        return cluster.bulkWrite(clientSession, models, options);
    }
}
