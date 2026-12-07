# Versioning policy

random-data-generator-java publishes `io.github.frikit:random-data-generator-junit`,
`io.github.frikit:random-data-generator-jackson` and `io.github.frikit:random-data-generator-spring-boot-starter`
with `MAJOR.MINOR.PATCH` version numbers. The first release is 0.1.0.

Before 1.0.0:

- A **minor** release, such as 0.2.0, may remove public API or change it incompatibly, may change seeded output,
  and may raise the minimum Java, JUnit, Jackson or Spring Boot version; the [changelog](CHANGELOG.md) lists each
  such change.
- A **patch** release, such as 0.1.1, only fixes bugs.

From 1.0.0 the modules follow [Semantic Versioning](https://semver.org/spec/v2.0.0.html):

- A **major** release, such as 2.0.0, is the only kind that removes public API, changes it incompatibly, or
  raises the minimum Java, JUnit, Jackson or Spring Boot version.
- A **minor** release, such as 1.1.0, adds features and keeps existing public API and behavior compatible.
- A **patch** release, such as 1.0.1, only fixes bugs.

Below, a major line is a major version from 1.0.0, such as 1.x, and a `0.N` line before it, such as 0.2.0 and its
patch releases. Before the first release the development line can still change in any commit. These modules version
on their own, apart from [random-data-generator-core](https://github.com/frikit/random-data-generator-core): from
1.0.0 the 1.x line depends on core 1.x, and each GitHub Release names the core version that it was built and tested
with.

The public API is:

- the public types and members in `io.github.frikit.rdg.junit`, `io.github.frikit.rdg.jackson` and
  `io.github.frikit.rdg.spring`, and the automatic module names of the three jars;
- the names that configure them: the Spring Boot properties `rdg.*`, the bean names of the auto-configuration, the
  JUnit settings `rdg.junit.*` and their `RDG_JUNIT_*` environment variables, and the JUnit report entries
  `rdg.seed` and `rdg.recipe`;
- the replay commands that the JUnit extension prints, so a command that a release printed replays with every later
  release of its major line.

From 1.0.0, public API is deprecated in a minor release before a major release removes it: the deprecation names
its replacement, and the [changelog](CHANGELOG.md) lists it. Before 1.0.0 a minor release may remove it directly,
and the changelog lists the removal. Only the latest release is maintained, and fixes are not backported to earlier
ones.

No version is released yet; the first release will be `0.1.0`.
The repository development line is `0.1.0-SNAPSHOT`.

## Determinism

The values come from core, so its
[determinism contract](https://github.com/frikit/random-data-generator-core/blob/main/VERSIONING.md#determinism)
applies: within a release, the same seed and configuration always produce the same output. These modules draw no
values of their own: the JUnit extension picks a fresh seed for an unpinned run and reports it, and derives each
test's `GeneratorConfig` from that seed or from the one that `@RdgSeed` or a replay command gives; the starter builds
its `GeneratorConfig` from the `rdg.*` properties. A release of
these modules within a major line keeps the seed and configuration that a test or a set of properties gives, so a
seeded test changes values only when it moves to a core release that changes them. Before 1.0.0, a minor release may
change them, and the changelog lists each such change.

## Platform requirements

| Module | Requirement |
|:---|:---|
| All modules | Java 17 or later |
| `random-data-generator-junit` | JUnit 6 (Jupiter 6.1) |
| `random-data-generator-jackson` | Jackson 3 (`tools.jackson`) |
| `random-data-generator-spring-boot-starter` | Spring Boot 4 |

Every module runs on Java 17, and every release of a major line keeps it there: the build compiles each module with
`--release 17` against the Java 17 API, its Gradle module metadata declares Java 17 (`org.gradle.jvm.version`), and
CI runs its tests on Java 17. Building random-data-generator-java itself needs JDK 21 or later.

Each release is compiled and tested against one version of JUnit, Jackson and Spring Boot: the versions in
`gradle/libs.versions.toml` (JUnit 6.1.3, Jackson 3.3.0 and Spring Boot 4.2.0 when this section was last changed).
Each module's published POM names its own platform as a dependency and no other: `random-data-generator-junit` names
`junit-jupiter-api`, `random-data-generator-jackson` names `jackson-databind`, and the starter names
`spring-boot-autoconfigure`. Those are the versions a release is known to work with. No
build or CI job runs the modules on an earlier version of the same major line, such as JUnit 6.0, Jackson 3.0 or
Spring Boot 4.0 and 4.1, so such a combination is untested, and the table above promises nothing below the tested
versions.

A build that takes its versions from the BOM of an earlier Spring Boot 4 has to let that BOM decide every version.
With Gradle's `platform(...)` a BOM only recommends: the starter's POM then raises `spring-boot-autoconfigure`, and
through it `spring-boot`, to the starter's version while `spring-boot-test` and `spring-boot-test-autoconfigure` stay
on the BOM's, and Spring does not support a Spring Boot of mixed versions. The starter's POM names neither JUnit nor
Jackson. A build that also uses `random-data-generator-junit` or `random-data-generator-jackson` gets their requests
for `junit-jupiter-api` and `jackson-databind` in the same way, above the versions of the BOM. Use
`enforcedPlatform(...)` there; a BOM that Maven imports in `dependencyManagement` already decides. The modules then
run on that BOM's JUnit, Jackson and Spring Boot, which is one of the untested combinations above.

## Where to look

- [CHANGELOG.md](CHANGELOG.md) — per-release notes (Keep a Changelog format).
- [GitHub Releases](https://github.com/frikit/random-data-generator-java/releases) and
  [Maven Central](https://central.sonatype.com/namespace/io.github.frikit) — published versions.
