// tag::imports[]
import { AutoEncryptionSettings, MongoClientSettings } from "java:com.mongodb";
import {
    AbstractMongoConfiguration,
    MongoClientSettingsBuilderCustomizer,
    NamedMongoConfiguration
} from "java:io.micronaut.configuration.mongo.core";
import { Singleton } from "java:jakarta.inject";
import { UuidRepresentation } from "java:org.bson";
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

        clientSettings
            .autoEncryptionSettings(AutoEncryptionSettings.builder()
                .keyVaultNamespace(keyVaultNamespace)
                .kmsProviders({ local: { key: new Uint8Array(96) } })
                .build())
            .uuidRepresentation(UuidRepresentation.STANDARD);
    }
}
// end::clazz[]
