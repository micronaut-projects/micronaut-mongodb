// tag::imports[]
import { MongoClient } from "java:com.mongodb.reactivestreams.client";
import { Inject, Named, Singleton } from "java:jakarta.inject";
import { Publisher } from "java:org.reactivestreams";
// end::imports[]

// tag::clazz[]
@Singleton
export class NamedClientService {

    @Inject
    @Named("another")
    private mongoClient!: MongoClient;

    databaseNames(): Publisher<string> {
        return this.mongoClient.listDatabaseNames();
    }
}
// end::clazz[]
