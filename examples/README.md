# random-data-generator-java examples

This folder contains test-based consumer builds of the three modules that this repository publishes:
`io.github.frikit:random-data-generator-junit`, `random-data-generator-jackson` and
`random-data-generator-spring-boot-starter`. The examples that use core alone live in random-data-generator-core.

Default example version: `0.2.0-SNAPSHOT`

The Gradle and Maven integration examples also name random-data-generator-core, which versions on its own; their
default is `coreVersion` from `gradle.properties`. The scripts pass the versions under test instead of editing the
example build files.

`./scripts/verify_examples_local.sh` needs Maven (`mvn`) on the path, and:

- verifies Java 21+
- installs core at `coreRevision` to Maven local with `scripts/install_core.sh` when `coreVersion` names a
  development build; a core release comes from Maven Central
- publishes the `random-data-generator-*` artifacts of this repository to Maven local
- runs the Gradle and Maven integration examples against them, with `coreVersion` as the core version
- runs the Java 21 named-module consumers (`verifyJpms`)

To point the examples at a different version, set `RDG_VERSION` or the build-tool-specific property:

- Gradle: `-PrdgVersion=<version>`
- Maven: `-Drdg.version=<version>`

The core version has its own: `-PrdgCoreVersion=<version>` or `RDG_CORE_VERSION` for Gradle, and
`-Drdg.core.version=<version>` for Maven. `verify_examples_local.sh` always passes `coreVersion`.

## Matrix

Each example's README lists what its tests show.

- Java + Gradle integration modules: `examples/java-gradle-integrations` — `random-data-generator-jackson` on
  Jackson 3, the Spring Boot starter and its `rdg.*` properties, and `random-data-generator-junit` replay of a
  failing test and of a `@MethodSource` factory's arguments
- Java + Maven integration modules: `examples/java-maven-integrations` — the Gradle integration example's checks,
  with the Maven replay commands
- Java 21 + Gradle named modules: `examples/java-jpms` — named-module consumers of the Jackson and JUnit modules

`scripts/verify_examples_central.sh` runs the two integration examples against a published release on Maven Central,
without Maven local; see the [release runbook](../docs/release-runbook.md#post-release).
