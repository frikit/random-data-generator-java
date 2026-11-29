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
    api(libs.junit.jupiter.api)

    testImplementation(libs.junit.jupiter.params)
    testImplementation(libs.junit.platform.testkit)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}
