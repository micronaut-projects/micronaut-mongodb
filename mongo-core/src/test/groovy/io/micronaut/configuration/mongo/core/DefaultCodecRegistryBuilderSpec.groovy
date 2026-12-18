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

import io.micronaut.context.BeanProvider
import io.micronaut.context.env.Environment
import io.micronaut.core.annotation.Introspected
import io.micronaut.runtime.ApplicationConfiguration
import io.micronaut.serde.SerdeRegistry
import io.micronaut.serde.annotation.Serdeable
import org.bson.codecs.configuration.CodecConfigurationException
import org.bson.codecs.configuration.CodecRegistry
import org.bson.codecs.pojo.annotations.BsonDiscriminator
import spock.lang.Specification

class DefaultCodecRegistryBuilderSpec extends Specification {

    void "without packages every introspected discriminator type is registered"() {
        given:
        CodecRegistry registry = build(configuration([]))

        expect:
        registry.get(DiscriminatedAnimal) != null
        registry.get(DiscriminatedCat) != null

        when: "nothing names a type without a discriminator"
        registry.get(PlainBook)

        then:
        thrown(CodecConfigurationException)
    }

    void "with packages only the discriminator types in them are registered"() {
        given:
        CodecRegistry registry = build(configuration(['other']))

        when:
        registry.get(DiscriminatedAnimal)

        then:
        thrown(CodecConfigurationException)

        when:
        CodecRegistry included = build(configuration([DefaultCodecRegistryBuilderSpec.package.name]))

        then:
        included.get(DiscriminatedAnimal) != null
    }

    void "without packages every introspected serdeable type has a Micronaut Serialization codec"() {
        given:
        DefaultMongoConfiguration configuration = configuration([])
        configuration.useSerde = true
        CodecRegistry registry = build(configuration)

        expect:
        registry.get(SerdeableBook) != null

        when: "a type that is not serdeable has none"
        registry.get(PlainBook)

        then:
        thrown(CodecConfigurationException)
    }

    private CodecRegistry build(DefaultMongoConfiguration configuration) {
        SerdeRegistry serdeRegistry = Stub()
        BeanProvider<SerdeRegistry> serdeRegistryProvider = Stub() {
            find(null) >> Optional.of(serdeRegistry)
        }
        Environment environment = Stub()
        return new DefaultCodecRegistryBuilder(environment, serdeRegistryProvider).build(configuration)
    }

    private static DefaultMongoConfiguration configuration(List<String> packageNames) {
        DefaultMongoConfiguration configuration = new DefaultMongoConfiguration(new ApplicationConfiguration())
        configuration.packageNames = packageNames
        configuration.automaticClassModels = false
        return configuration
    }

    @Introspected
    @BsonDiscriminator
    static class DiscriminatedAnimal {
        String name
    }

    @Introspected
    @BsonDiscriminator
    static class DiscriminatedCat extends DiscriminatedAnimal {
        boolean indoor
    }

    static class PlainBook {
        String title
    }

    @Serdeable
    static class SerdeableBook {
        String title
    }
}
