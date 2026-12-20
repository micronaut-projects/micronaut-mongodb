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
package io.micronaut.configuration.mongo.reactive

import com.mongodb.MongoClientSettings
import com.mongodb.MongoDriverInformation
import com.mongodb.ReadConcern
import com.mongodb.ReadPreference
import com.mongodb.WriteConcern
import com.mongodb.reactivestreams.client.MongoClient
import com.mongodb.reactivestreams.client.MongoCluster
import com.mongodb.connection.ClusterConnectionMode
import com.mongodb.connection.ClusterDescription
import com.mongodb.connection.ClusterType
import io.micronaut.configuration.mongo.core.dev.GenerationCodecRegistry
import org.bson.Document
import org.bson.UuidRepresentation
import org.bson.codecs.UuidCodec
import org.bson.codecs.configuration.CodecRegistry
import spock.lang.Specification

import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.util.concurrent.TimeUnit

/**
 * The reactive client of a generation runs every operation on the cluster it was given, and closes only a client of
 * its own.
 */
class DevelopmentReactiveMongoClientSpec extends Specification {

    private static final List<String> CLIENT_METHODS = ['close', 'getClusterDescription', 'appendMetadata']
    private static final List<String> SETTINGS = ['getCodecRegistry', 'getReadPreference', 'getWriteConcern', 'getReadConcern', 'getTimeout']

    void "over a retained client, the operations run on the cluster of the codecs of the generation"() {
        given:
        Recorder cluster = new Recorder(MongoCluster)
        Recorder retained = new Recorder(MongoClient, cluster.proxy)
        GenerationCodecRegistry codecs = new GenerationCodecRegistry(MongoClientSettings.defaultCodecRegistry)

        when:
        DevelopmentReactiveMongoClient client = DevelopmentReactiveMongoClient.over(retained.proxy as MongoClient, codecs,
            MongoClientSettings.builder().uuidRepresentation(UuidRepresentation.STANDARD).build())

        then: "the cluster resolves the codecs of the generation, with the UUID representation of its settings"
        retained.calls*.name == ['withCodecRegistry']
        CodecRegistry given = retained.calls[0].args[0] as CodecRegistry
        given.get(Integer) != null
        codecs.isRequested(Integer.name)
        (given.get(UUID) as UuidCodec).uuidRepresentation == UuidRepresentation.STANDARD
        cluster.calls*.name == SETTINGS

        when:
        retained.calls.clear()
        cluster.calls.clear()
        List<Method> operations = delegated()
        operations.each { Method method -> method.invoke(client, arguments(method)) }

        then:
        operations*.name.toSet().containsAll(['withReadPreference', 'getDatabase', 'startSession', 'listDatabases', 'watch', 'bulkWrite'])
        cluster.calls*.signature == operations*.toGenericString()
        cluster.calls.every { it.args == arguments(it.method) as List }
        retained.calls.empty

        when:
        client.getClusterDescription()
        client.appendMetadata(Recorder.METADATA)
        client.close()

        then:
        retained.calls*.name == ['getClusterDescription', 'appendMetadata']
        cluster.calls.size() == operations.size()

        and:
        client.codecRegistry.is(Recorder.CODECS)
        client.readPreference == ReadPreference.secondary()
        client.writeConcern == WriteConcern.MAJORITY
        client.readConcern == ReadConcern.MAJORITY
        client.getTimeout(TimeUnit.SECONDS) == 3
        !client.isCodecRequested(Document.name)
        cluster.calls.size() == operations.size()
    }

    void "over a client of its own, the operations run on it and closing the client closes it"() {
        given:
        Recorder owned = new Recorder(MongoClient)
        owned.timeout = null
        GenerationCodecRegistry codecs = new GenerationCodecRegistry(MongoClientSettings.defaultCodecRegistry)

        when:
        DevelopmentReactiveMongoClient client = DevelopmentReactiveMongoClient.owning(owned.proxy as MongoClient, codecs)
        client.getDatabase('test')
        client.close()

        then:
        owned.calls*.name == SETTINGS + ['getDatabase', 'close']
        client.getTimeout(TimeUnit.SECONDS) == null

        when:
        codecs.get(Document)

        then:
        client.isCodecRequested(Document.name)
    }

    private static List<Method> delegated() {
        MongoClient.methods.findAll { Method method ->
            !Modifier.isStatic(method.modifiers) && !method.isDefault() && !(method.name in CLIENT_METHODS) && !(method.name in SETTINGS)
        }.sort { it.toGenericString() }
    }

    private static Object[] arguments(Method method) {
        method.parameterTypes.collect { Class<?> type -> Recorder.argument(type) } as Object[]
    }

    /**
     * A driver type that records the calls made on it.
     */
    static final class Recorder implements InvocationHandler {

        static final CodecRegistry CODECS = MongoClientSettings.defaultCodecRegistry
        static final MongoDriverInformation METADATA = MongoDriverInformation.builder().driverName('test').build()
        private static final Map<Class<?>, Object> ARGUMENTS = [
            (TimeUnit)    : TimeUnit.MILLISECONDS,
            (Long.TYPE)   : 5L,
            (Class)       : Document,
            (List)        : [new Document()],
            (String)      : 'name',
        ]

        final List<Call> calls = []
        final Object proxy
        private final Object derived
        Long timeout = 3000L

        Recorder(Class<?> type, Object derived = null) {
            this.proxy = Proxy.newProxyInstance(getClass().classLoader, [type] as Class[], this)
            this.derived = derived
        }

        /**
         * @return The same argument for each parameter of the type: a value, an inert implementation of an
         * interface, or {@code null}
         */
        static synchronized Object argument(Class<?> type) {
            if (!ARGUMENTS.containsKey(type)) {
                ARGUMENTS[type] = type.isInterface() ? Proxy.newProxyInstance(Recorder.classLoader, [type] as Class[], { p, m, a -> null } as InvocationHandler) : null
            }
            ARGUMENTS[type]
        }

        @Override
        Object invoke(Object self, Method method, Object[] args) {
            if (method.declaringClass == Object) {
                return method.name == 'hashCode' ? System.identityHashCode(self) : method.name == 'equals' ? self.is(args[0]) : 'Recorder'
            }
            calls << new Call(method, (args ?: []) as List)
            switch (method.name) {
                case 'getCodecRegistry': return CODECS
                case 'getReadPreference': return ReadPreference.secondary()
                case 'getWriteConcern': return WriteConcern.MAJORITY
                case 'getReadConcern': return ReadConcern.MAJORITY
                case 'getTimeout': return timeout == null ? null : ((TimeUnit) args[0]).convert(timeout, TimeUnit.MILLISECONDS)
                case 'getClusterDescription': return new ClusterDescription(ClusterConnectionMode.SINGLE, ClusterType.UNKNOWN, [])
                case 'withCodecRegistry': return derived ?: proxy
                default: return null
            }
        }
    }

    static final class Call {
        final Method method
        final List<Object> args

        Call(Method method, List<Object> args) {
            this.method = method
            this.args = args
        }

        String getName() {
            method.name
        }

        String getSignature() {
            method.toGenericString()
        }
    }
}
