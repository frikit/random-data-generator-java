# Versioning policy

random-data-generator-java publishes `io.github.frikit:random-data-generator-junit`,
`io.github.frikit:random-data-generator-jackson` and `io.github.frikit:random-data-generator-spring-boot-starter`
with `MAJOR.MINOR.PATCH` version numbers and follows [Semantic Versioning](https://semver.org/spec/v2.0.0.html) from
its first release, 1.0.0:

- A **major** release, such as 2.0.0, is the only kind that removes public API, changes it incompatibly, or
  raises the minimum Java, JUnit, Jackson or Spring Boot version.
- A **minor** release, such as 1.1.0, adds features and keeps existing public API and behavior compatible.
- A **patch** release, such as 1.0.1, only fixes bugs.

Until 1.0.0 nothing is promised: the API and seeded output may change in any commit. These modules version on their
own, apart from [random-data-generator-core](https://github.com/frikit/random-data-generator-core): the 1.x line
depends on core 1.x, and the changelog names the core version that each release was built and tested with.

The public API is:

- the public types and members in `io.github.frikit.rdg.junit`, `io.github.frikit.rdg.jackson` and
  `io.github.frikit.rdg.spring`, and the automatic module names of the three jars;
- the names that configure them: the Spring Boot properties `rdg.*`, the bean names of the auto-configuration, the
  JUnit settings `rdg.junit.*` and their `RDG_JUNIT_*` environment variables, and the JUnit report entries
  `rdg.seed` and `rdg.recipe`;
- the replay commands that the JUnit extension prints, so a command that a release printed replays with every later
  release of its major line.

Public API is deprecated in a minor release before a major release removes it: the deprecation names its
replacement, and the [changelog](CHANGELOG.md) lists it. Only the latest release is maintained, and fixes are not
backported to earlier ones.

No stable release exists yet; the first will be `1.0.0`.
The repository development line is `1.0.0-SNAPSHOT`.

## Determinism

The values come from core, so its
[determinism contract](https://github.com/frikit/random-data-generator-core/blob/main/VERSIONING.md#determinism)
applies: within a release, the same seed and configuration always produce the same output. These modules draw no
values of their own: the JUnit extension picks a fresh seed for an unpinned run and reports it, and derives each
test's `GeneratorConfig` from that seed or from the one that `@RdgSeed` or a replay command gives; the starter builds
its `GeneratorConfig` from the `rdg.*` properties. A minor or patch release of
these modules keeps the seed and configuration that a test or a set of properties gives, so a seeded test changes
values only when it moves to a core release that changes them.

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

## Where to look

- [CHANGELOG.md](CHANGELOG.md) — per-release notes (Keep a Changelog format).
- [GitHub Releases](https://github.com/frikit/random-data-generator-java/releases) and
  [Maven Central](https://central.sonatype.com/namespace/io.github.frikit) — published versions.
