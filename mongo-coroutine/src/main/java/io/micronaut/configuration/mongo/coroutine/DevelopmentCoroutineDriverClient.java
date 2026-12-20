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
package io.micronaut.configuration.mongo.coroutine;

import com.mongodb.MongoClientSettings;
import com.mongodb.reactivestreams.client.MongoClient;
import com.mongodb.reactivestreams.client.MongoCluster;
import io.micronaut.configuration.mongo.core.dev.AbstractReactiveGenerationMongoClient;
import io.micronaut.configuration.mongo.core.dev.DevelopmentMongoSettings;
import io.micronaut.configuration.mongo.core.dev.GenerationCodecRegistry;
import io.micronaut.core.annotation.Internal;

/**
 * The reactive driver client that the coroutine {@code MongoClient} bean of a generation wraps in development mode.
 * The coroutine client is a final wrapper over a reactive driver client, so the codecs of the generation are applied
 * by this one. Over a retained client, it runs the operations on the cluster of that client with the codec registry
 * of the generation, so that the retained client holds no codec of the application, and closing it leaves the
 * retained client open. Over a client of its own, which development mode does not retain, it runs them on that client
 * and closes it. It is a bean of its own type only, never a reactive {@link MongoClient} bean.
 *
 * @author graemerocher
 * @since 6.3.0
 */
@Internal
final class DevelopmentCoroutineDriverClient extends AbstractReactiveGenerationMongoClient {

    private DevelopmentCoroutineDriverClient(MongoClient client, MongoCluster cluster, boolean owned, GenerationCodecRegistry codecs) {
        super(client, cluster, owned, codecs);
    }

    /**
     * @param retained The retained client
     * @param codecRegistry The codec registry of the generation
     * @return A client that runs the operations on the retained one with the codecs of the generation
     */
    static DevelopmentCoroutineDriverClient over(MongoClient retained, GenerationCodecRegistry codecRegistry, MongoClientSettings settings) {
        return new DevelopmentCoroutineDriverClient(retained, retained.withCodecRegistry(DevelopmentMongoSettings.clusterCodecRegistry(codecRegistry, settings)), false, codecRegistry);
    }

    /**
     * @param client A client of the generation
     * @param codecRegistry The codec registry the client was created with
     * @return A client that runs the operations on it and closes it
     */
    static DevelopmentCoroutineDriverClient owning(MongoClient client, GenerationCodecRegistry codecRegistry) {
        return new DevelopmentCoroutineDriverClient(client, client, true, codecRegistry);
    }
}
