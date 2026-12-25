import { DefaultMongoConfiguration } from "java:io.micronaut.configuration.mongo.core";
import { Property } from "java:io.micronaut.context.annotation";
import { MicronautTest } from "java:io.micronaut.test.extensions.junit5.annotation";
import { Inject } from "java:jakarta.inject";
import { UuidRepresentation } from "java:org.bson";
import { Assertions, Test } from "java:org.junit.jupiter.api";

@Property({ name: "spec.name", value: "AutoEncryptionCustomizerTest" })
@Property({ name: "mongodb.uri", value: "mongodb://localhost:27017/app" })
@MicronautTest({ startApplication: false })
export class AutoEncryptionCustomizerTest {

    @Inject
    private configuration!: DefaultMongoConfiguration;

    @Test
    customizesTheClientSettings(): void {
        const settings = this.configuration.buildSettings();
        const encryption = settings.getAutoEncryptionSettings()!;

        Assertions.assertNotNull(encryption);
        Assertions.assertEquals("encryption.__keyVault", encryption.getKeyVaultNamespace());
        const key: any = encryption.getKmsProviders().get("local")!.get("key");
        Assertions.assertEquals("byte[]", key.getClass().getSimpleName());
        Assertions.assertEquals(96, key.length);
        Assertions.assertEquals(UuidRepresentation.STANDARD, settings.getUuidRepresentation());
    }
}
