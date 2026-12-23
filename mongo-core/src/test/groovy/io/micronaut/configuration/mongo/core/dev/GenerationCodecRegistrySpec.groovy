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
package io.micronaut.configuration.mongo.core.dev

import com.mongodb.MongoClientSettings
import org.bson.Document
import org.bson.codecs.configuration.CodecRegistry
import spock.lang.Specification

import java.lang.reflect.Type

/**
 * The registry of a generation records the classes a codec was asked for, by every lookup of the driver.
 */
class GenerationCodecRegistrySpec extends Specification {

    private static final CodecRegistry DEFAULTS = MongoClientSettings.defaultCodecRegistry

    void "every lookup records the class, and returns the codec of the registry it delegates to"() {
        given:
        GenerationCodecRegistry registry = new GenerationCodecRegistry(DEFAULTS)

        expect:
        !registry.isRequested(type.name)

        when:
        def codec = lookup(registry)

        then:
        codec != null
        codec.encoderClass == type
        registry.isRequested(type.name)
        !registry.isRequested(Document.name) || type == Document

        where:
        type     | lookup
        Document | { GenerationCodecRegistry r -> r.get(Document) }
        List     | { GenerationCodecRegistry r -> r.get(List, [String] as List<Type>) }
        Integer  | { GenerationCodecRegistry r -> r.get(Integer, DEFAULTS) }
        List     | { GenerationCodecRegistry r -> r.get(List, [Integer] as List<Type>, DEFAULTS) }
    }

    void "a lookup with type arguments made on the registry records the arguments its codec asks for"() {
        given:
        GenerationCodecRegistry registry = new GenerationCodecRegistry(DEFAULTS)

        when:
        registry.get(Map, [String, Document] as List<Type>)

        then:
        registry.isRequested(Map.name)
        registry.isRequested(Document.name)
    }
}
