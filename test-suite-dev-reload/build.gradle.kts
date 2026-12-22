plugins {
    id("io.micronaut.build.internal.java-base")
    // reports the coverage of the reload tests, which exercise the development mode classes of the modules
    id("io.micronaut.build.internal.quality-checks")
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

dependencies {
    testImplementation(platform(mn.micronaut.core.bom))
    testImplementation(projects.micronautMongoSync)
    testImplementation(projects.micronautMongoReactive)
    testImplementation(projects.micronautMongoCoroutine)
    testImplementation(mn.reactor)
    testImplementation(mn.micronaut.dev.tck)
    // the reload harness compiles the application under test with the processors on the test classpath
    testImplementation(mn.micronaut.inject.java)
    testImplementation(projects.testSuiteUtils)
    testImplementation(platform(mnTest.boms.testcontainers))
    testImplementation(libs.testcontainers.mongodb)
    testImplementation(mnLogging.logback.classic)
    testImplementation(mnTest.junit.jupiter.api)
    testRuntimeOnly(mnTest.junit.jupiter.engine)
    testRuntimeOnly(mnTest.junit.platform.launcher)
}
