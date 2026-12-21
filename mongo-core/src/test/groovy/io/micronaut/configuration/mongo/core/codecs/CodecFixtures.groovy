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
package io.micronaut.configuration.mongo.core.codecs

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable
import org.bson.codecs.pojo.annotations.BsonDiscriminator

// the types the codec registry builder spec looks codecs up for, in a package of their own

@Introspected
@BsonDiscriminator
class DiscriminatedAnimal {
    String name
}

@Introspected
@BsonDiscriminator
class DiscriminatedCat extends DiscriminatedAnimal {
    boolean indoor
}

// introspected, but neither serdeable nor discriminated
@Introspected
class PlainBook {
    String title
}

@Serdeable
class SerdeableBook {
    String title
}

@Serdeable
class OtherSerdeableBook {
    String title
}

@Serdeable
class DeserializableBook {
    String title
}
