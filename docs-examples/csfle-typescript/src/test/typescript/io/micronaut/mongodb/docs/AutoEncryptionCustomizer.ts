// tag::imports[]
import { AutoEncryptionSettings, MongoClientSettings } from "java:com.mongodb";
import {
    AbstractMongoConfiguration,
    MongoClientSettingsBuilderCustomizer,
    NamedMongoConfiguration
} from "java:io.micronaut.configuration.mongo.core";
import { Singleton } from "java:jakarta.inject";
import { UuidRepresentation } from "java:org.bson";
import { Map } from "java:java.util";
// end::imports[]
import { Requires } from "java:io.micronaut.context.annotation";

@Requires({ property: "spec.name", value: "AutoEncryptionCustomizerTest" })
// tag::clazz[]
@Singleton
export class AutoEncryptionCustomizer implements MongoClientSettingsBuilderCustomizer {

    customize(configuration: AbstractMongoConfiguration, clientSettings: MongoClientSettings.Builder): void {
        let keyVaultNamespace = "encryption.__keyVault";
        if (configuration instanceof NamedMongoConfiguration) {
            keyVaultNamespace = `encryption.${configuration.getServerName()}.__keyVault`;
        }

        const kmsProviders = Map.of("local", Map.of("key", new Uint8Array(96)));

        clientSettings
            .autoEncryptionSettings(AutoEncryptionSettings.builder()
                .keyVaultNamespace(keyVaultNamespace)
                .kmsProviders(kmsProviders)
                .build())
            .uuidRepresentation(UuidRepresentation.STANDARD);
    }
}
// end::clazz[]
