plugins {
    `java-library`
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

dependencies {
    api("io.github.frikit:random-data-generator-core:${providers.gradleProperty("coreVersion").get()}")
    api(libs.spring.boot.autoconfigure)
    // The @RdgTest slice meta-annotations come from the Spring Boot test stack; consumers
    // already provide it through spring-boot-starter-test, so it must not leak into the POM.
    compileOnly(libs.spring.boot.starter.test)
    compileOnly(libs.junit.jupiter.api)
    annotationProcessor(libs.spring.boot.configuration.processor)

    testImplementation(libs.spring.boot.starter.test)
    // The tests run RdgExtension beside the SpringExtension of @RdgTest. Test scope only: the published POM
    // does not name the JUnit module.
    testImplementation(project(":junit"))
    // Jackson 3 (tools.jackson), the generation Spring Boot 4 auto-configures by default; the tests
    // read the packaged configuration metadata with it.
    testImplementation(libs.jackson.databind)
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

// The configuration processor merges META-INF/additional-spring-configuration-metadata.json from the processed
// resources into the generated metadata, so a change to that file must recompile (Spring Boot reference,
// configuration metadata annotation processor).
tasks.named("compileJava") {
    inputs.files(tasks.named("processResources"))
}

tasks.test {
    useJUnitPlatform()
}
