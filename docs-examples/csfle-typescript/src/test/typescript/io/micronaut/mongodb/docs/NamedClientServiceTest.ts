import { MicronautTest } from "java:io.micronaut.test.extensions.junit5.annotation";
import { Inject } from "java:jakarta.inject";
import { Assertions, Test } from "java:org.junit.jupiter.api";
import { NamedClientService } from "./NamedClientService";

// The MongoDB container URI of the "another" server is supplied by io.micronaut.mongodb.support.MongoTestPropertySourceLoader
// for the "mongodb" environment
@MicronautTest({ startApplication: false, environments: ["mongodb"] })
export class NamedClientServiceTest {

    @Inject
    private namedClientService!: NamedClientService;

    @Test
    async listsTheDatabasesOfTheNamedClient(): Promise<void> {
        const names: string[] = [];
        for await (const name of this.namedClientService.databaseNames()) {
            names.push(name);
        }

        Assertions.assertTrue(names.includes("admin"), names.join());
    }
}
