/*
 * Publishing conventions for random-data-generator's published modules.
 *
 * Applies maven-publish + signing, attaches sources/javadoc jars, sets the
 * Automatic-Module-Name manifest attribute, and creates the "mavenJava"
 * publication with the module's Central-Portal-ready POM. Signing activates
 * only when GPG_SIGNING_KEY and GPG_SIGNING_PASSWORD are present in the
 * environment (CI release workflow).
 *
 * Maven Central uploads are exposed to the root com.gradleup.nmcp.aggregation
 * plugin. Run
 * `./gradlew publishAggregationToCentralPortal` to push the signed bundle
 * to https://central.sonatype.com.
 */
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.jvm.tasks.Jar

plugins {
    `maven-publish`
    signing
}

apply(plugin = "com.gradleup.nmcp")

val moduleDescriptions =
    mapOf(
        "jackson" to
            "Jackson 3 (tools.jackson) serialization integration for random-data-generator (databind module wiring on top of random-data-generator-core).",
        "junit" to
            "JUnit Jupiter extension for random-data-generator: per-test seed management with @RdgSeed pinning, seeded GeneratorConfig parameter injection, and failure-seed reporting for reproducible test runs.",
        "spring-boot-starter" to
            "Spring Boot 4.x auto-configuration for random-data-generator: registers GeneratorConfig, ProviderHub, and RdgObjectFakerFactory beans driven by rdg.* application properties.",
    )
val moduleNames =
    mapOf(
        "jackson" to "io.github.frikit.rdg.jackson",
        "junit" to "io.github.frikit.rdg.junit",
        "spring-boot-starter" to "io.github.frikit.rdg.spring.boot.starter",
    )

afterEvaluate {
    val componentName =
        when {
            components.names.contains("java") -> "java"
            components.names.contains("javaPlatform") -> "javaPlatform"
            else -> null
        }
    if (componentName == null || project.name !in moduleDescriptions.keys) {
        return@afterEvaluate
    }

    if (componentName != "javaPlatform") {
        extensions.findByType(JavaPluginExtension::class.java)?.apply {
            withSourcesJar()
            withJavadocJar()
        }

        tasks.withType<Jar>().configureEach {
            from(rootProject.file("LICENSE")) {
                into("META-INF")
            }
        }

        tasks.named<Jar>("jar").configure {
            manifest {
                attributes(
                    "Automatic-Module-Name" to moduleNames.getValue(project.name),
                    "Implementation-Version" to project.version,
                )
            }
        }
    }

    publishing {
        publications {
            if (findByName("mavenJava") == null) {
                create<MavenPublication>("mavenJava") {
                    val publishedArtifactId = "random-data-generator-${project.name}"
                    artifactId = publishedArtifactId
                    from(components[componentName])
                    pom {
                        name.set(publishedArtifactId)
                        description.set(moduleDescriptions.getValue(project.name))
                        url.set("https://github.com/frikit/random-data-generator-java")
                        licenses {
                            license {
                                name.set("MIT License")
                                url.set("https://opensource.org/license/mit/")
                            }
                        }
                        developers {
                            developer {
                                id.set("frikit")
                                name.set("Victor Osipov")
                                email.set("ofrikit94@gmail.com")
                            }
                        }
                        scm {
                            url.set("https://github.com/frikit/random-data-generator-java")
                            connection.set("scm:git:https://github.com/frikit/random-data-generator-java.git")
                            developerConnection.set(
                                "scm:git:ssh://git@github.com/frikit/random-data-generator-java.git",
                            )
                        }
                    }
                }
            }
        }
    }

    signing {
        val signingKey = providers.environmentVariable("GPG_SIGNING_KEY").orNull
        val signingPassword = providers.environmentVariable("GPG_SIGNING_PASSWORD").orNull
        if (signingKey != null && signingPassword != null) {
            useInMemoryPgpKeys(signingKey, signingPassword)
            sign(publishing.publications["mavenJava"])
        }
    }
}
