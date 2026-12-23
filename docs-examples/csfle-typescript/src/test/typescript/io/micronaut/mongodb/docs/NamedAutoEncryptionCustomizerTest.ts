import { NamedMongoConfiguration } from "java:io.micronaut.configuration.mongo.core";
import { Property } from "java:io.micronaut.context.annotation";
import { MicronautTest } from "java:io.micronaut.test.extensions.junit5.annotation";
import { Inject, Named } from "java:jakarta.inject";
import { Assertions, Test } from "java:org.junit.jupiter.api";

@Property({ name: "spec.name", value: "AutoEncryptionCustomizerTest" })
@Property({ name: "mongodb.servers.another.uri", value: "mongodb://localhost:27018/app" })
@MicronautTest({ startApplication: false })
export class NamedAutoEncryptionCustomizerTest {

    @Inject
    @Named("another")
    private configuration!: NamedMongoConfiguration;

    @Test
    usesTheServerNameInTheKeyVaultNamespace(): void {
        const encryption = this.configuration.buildSettings().getAutoEncryptionSettings()!;

        Assertions.assertNotNull(encryption);
        Assertions.assertEquals("encryption.another.__keyVault", encryption.getKeyVaultNamespace());
    }
}
