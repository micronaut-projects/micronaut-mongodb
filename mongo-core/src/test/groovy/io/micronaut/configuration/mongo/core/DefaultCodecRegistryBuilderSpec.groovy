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
package io.micronaut.configuration.mongo.core

import io.micronaut.configuration.mongo.core.codecs.DeserializableBook
import io.micronaut.configuration.mongo.core.codecs.DiscriminatedAnimal
import io.micronaut.configuration.mongo.core.codecs.DiscriminatedCat
import io.micronaut.configuration.mongo.core.codecs.OtherSerdeableBook
import io.micronaut.configuration.mongo.core.codecs.PlainBook
import io.micronaut.configuration.mongo.core.codecs.SerdeableBook
import io.micronaut.context.BeanProvider
import io.micronaut.context.env.Environment
import io.micronaut.runtime.ApplicationConfiguration
import io.micronaut.serde.SerdeRegistry
import io.micronaut.serde.annotation.Serdeable
import org.bson.codecs.configuration.CodecConfigurationException
import org.bson.codecs.configuration.CodecRegistry
import spock.lang.Specification

import java.util.stream.Stream

class DefaultCodecRegistryBuilderSpec extends Specification {

    void "without packages every introspected discriminator type is registered"() {
        given:
        CodecRegistry registry = build(configuration(packageNames))

        expect:
        registry.get(DiscriminatedAnimal) != null
        registry.get(DiscriminatedCat) != null

        when: "nothing names an introspected type without a discriminator"
        registry.get(PlainBook)

        then:
        thrown(CodecConfigurationException)

        where:
        packageNames << [[], null]
    }

    void "with packages only the discriminator types in them or their subpackages are registered"() {
        given:
        CodecRegistry registry = build(configuration(['other']))

        when:
        registry.get(DiscriminatedAnimal)

        then:
        thrown(CodecConfigurationException)

        when: "the parent package, which the POJO provider does not match the types of the subpackage against"
        CodecRegistry included = build(configuration([DefaultCodecRegistryBuilderSpec.package.name]))

        then: "the discriminator types are registered explicitly"
        included.get(DiscriminatedAnimal) != null
        included.get(DiscriminatedCat) != null

        when:
        included.get(PlainBook)

        then:
        thrown(CodecConfigurationException)
    }

    void "without packages every introspected serdeable type has a Micronaut Serialization codec"() {
        given:
        DefaultMongoConfiguration configuration = configuration([])
        configuration.useSerde = true
        CodecRegistry registry = build(configuration)

        expect:
        registry.get(SerdeableBook) != null
        registry.get(OtherSerdeableBook) != null

        when: "an introspected type that is not serdeable has none"
        registry.get(PlainBook)

        then:
        thrown(CodecConfigurationException)
    }

    void "with packages only the serdeable types the environment finds in them have a codec"() {
        given: "each scan finds a type the other does not"
        DefaultMongoConfiguration configuration = configuration(['example'])
        configuration.useSerde = true
        Environment environment = Stub() {
            scan(Serdeable.Serializable, 'example') >> { Stream.of(SerdeableBook) }
            scan(Serdeable.Deserializable, 'example') >> { Stream.of(DeserializableBook) }
        }
        CodecRegistry registry = build(configuration, environment)

        expect: "the types of both scans have a codec"
        registry.get(SerdeableBook) != null
        registry.get(DeserializableBook) != null

        when:
        registry.get(OtherSerdeableBook)

        then:
        thrown(CodecConfigurationException)
    }

    private CodecRegistry build(DefaultMongoConfiguration configuration) {
        Environment environment = Stub()
        return build(configuration, environment)
    }

    private CodecRegistry build(DefaultMongoConfiguration configuration, Environment environment) {
        SerdeRegistry serdeRegistry = Stub()
        BeanProvider<SerdeRegistry> serdeRegistryProvider = Stub() {
            find(null) >> Optional.of(serdeRegistry)
        }
        return new DefaultCodecRegistryBuilder(environment, serdeRegistryProvider).build(configuration)
    }

    private static DefaultMongoConfiguration configuration(List<String> packageNames) {
        DefaultMongoConfiguration configuration = new DefaultMongoConfiguration(new ApplicationConfiguration())
        configuration.packageNames = packageNames
        configuration.automaticClassModels = false
        return configuration
    }
}
