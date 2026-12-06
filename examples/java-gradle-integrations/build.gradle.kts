plugins {
    java
}

val rdgVersion =
    providers
        .gradleProperty("rdgVersion")
        .orElse(providers.environmentVariable("RDG_VERSION"))
        .orElse("1.0.0-SNAPSHOT")

// The random-data-generator-core version that the modules were built against (coreVersion in the repository's
// gradle.properties); core versions on its own.
val rdgCoreVersion =
    providers
        .gradleProperty("rdgCoreVersion")
        .orElse(providers.environmentVariable("RDG_CORE_VERSION"))
        .orElse("1.0.0-dev.d0d38f667db0")

repositories {
    if (providers.gradleProperty("rdgRepository").orNull != "central") {
        mavenLocal()
    }
    mavenCentral()
}

dependencies {
    implementation("io.github.frikit:random-data-generator-core:${rdgCoreVersion.get()}")
    implementation("io.github.frikit:random-data-generator-jackson:${rdgVersion.get()}")
    implementation("io.github.frikit:random-data-generator-spring-boot-starter:${rdgVersion.get()}")

    testImplementation("io.github.frikit:random-data-generator-junit:${rdgVersion.get()}")
    testImplementation("org.springframework.boot:spring-boot-starter-test:4.2.0")
    testImplementation("org.junit.jupiter:junit-jupiter-api:6.1.3")
    testImplementation("org.junit.jupiter:junit-jupiter-params:6.1.3")
    testImplementation("org.junit.platform:junit-platform-testkit:6.1.3")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:6.1.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:6.1.3")
}

tasks.test {
    useJUnitPlatform()
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}
