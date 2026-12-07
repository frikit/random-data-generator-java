# random-data-generator-java

[![tests + coverage](https://github.com/frikit/random-data-generator-java/actions/workflows/continuous-integration-workflow.yml/badge.svg)](https://github.com/frikit/random-data-generator-java/actions/workflows/continuous-integration-workflow.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-green.svg)](LICENSE)
[![docs](https://img.shields.io/badge/docs-frikit.github.io-blue.svg)](https://frikit.github.io/random-data-generator-core/java/)

Documentation: the [Java page](https://frikit.github.io/random-data-generator-core/java/) of the family's site, with
the JUnit, Jackson and Spring Boot guides.

random-data-generator is a seeded, locale-aware random and fake-data generation toolkit for Java 17 and later. This
repository holds its Java integrations: a JUnit Jupiter extension, a Jackson 3 module and a Spring Boot starter. The
engine and its API live in [random-data-generator-core](https://github.com/frikit/random-data-generator-core):

| Repository | What it adds |
|:---|:---|
| `random-data-generator-core` | Generators, object generation, schemas, provider hub, locale data |
| `random-data-generator-java` (this one) | JUnit, Jackson 3 and Spring Boot integrations |
| `random-data-generator-kotlin` | Kotlin DSL and Kotest extensions |
| `random-data-generator-scala` | Scala 3 API with ScalaTest and MUnit integrations |

random-data-generator continues kRandom (`io.github.frikit:krandom-*`), which is frozen at 4.1.0. These modules
start from the kRandom 4.1.0 `krandom-junit`, `krandom-jackson` and `krandom-spring-boot-starter` code under new
coordinates, a new package, `io.github.frikit.rdg`, and new names; [CHANGELOG.md](CHANGELOG.md) lists each rename.

## Modules

| Module | Purpose |
|:---|:---|
| `junit` | `random-data-generator-junit`: `RdgExtension` fixes the seed of each test, reports it when the test fails, and replays a failed run with `@RdgSeed` or the printed replay command |
| `jackson` | `random-data-generator-jackson`: `RdgJacksonModule` for Jackson 3 (`tools.jackson`), which writes a `Schema` as JSON Schema |
| `spring-boot-starter` | `random-data-generator-spring-boot-starter`: Spring Boot 4 auto-configuration of `GeneratorConfig`, `ProviderHub` and `RdgObjectFakerFactory` from `rdg.*` properties, and the `@RdgTest` test slice |
| `examples-e2e` | End-to-end form scenarios that write the JSON a real web form submits; not published |
| `examples/` | Standalone Gradle, Maven and Java 21 named-module consumers of the published modules |
| `docs/` | Release and development documentation |

## Current status

- No version is released yet; the first release will be `0.1.0`. Until then the API and seeded output may change;
  current repository development line: `0.1.0-SNAPSHOT`.
- Every published module runs on Java 17 or later; building the repository needs JDK 21 or later.
- Until random-data-generator-core is on Maven Central, the modules build against the core commit that
  `coreRevision` in [gradle.properties](gradle.properties) names: `scripts/install_core.sh` builds that commit and
  installs it to Maven local as `coreVersion`.
- CI runs the tests on Java 17, Java 21 and Java 25.
- Local quality checks are standardized through `./scripts/pre_commit_check.sh`.
- Will be published to Maven Central under `io.github.frikit`. See [`docs/release-runbook.md`](docs/release-runbook.md)
  for the release process.

## Install

Module coordinates (group `io.github.frikit`):

| Artifact | Java module name |
|:---|:---|
| `io.github.frikit:random-data-generator-junit` | `io.github.frikit.rdg.junit` (automatic module) |
| `io.github.frikit:random-data-generator-jackson` | `io.github.frikit.rdg.jackson` (automatic module) |
| `io.github.frikit:random-data-generator-spring-boot-starter` | `io.github.frikit.rdg.spring.boot.starter` (automatic module) |

Each module brings `random-data-generator-core` through its API dependency; from 1.0.0 the 1.x line of these modules
depends on core 1.x. The coordinates below are those of the coming first release.

```kotlin
dependencies {
    testImplementation("io.github.frikit:random-data-generator-junit:0.1.0")
    implementation("io.github.frikit:random-data-generator-jackson:0.1.0")
    implementation("io.github.frikit:random-data-generator-spring-boot-starter:0.1.0")
}
```

```xml
<dependency>
  <groupId>io.github.frikit</groupId>
  <artifactId>random-data-generator-junit</artifactId>
  <version>0.1.0</version>
  <scope>test</scope>
</dependency>
```

The JUnit module needs JUnit 6 (Jupiter 6.1), the Jackson module Jackson 3, and the starter Spring Boot 4. Each
release is built and tested against one version of each;
[VERSIONING.md](VERSIONING.md#platform-requirements) names them and says what a build on the BOM of an earlier
Spring Boot 4 has to do.

## JUnit

```java
import io.github.frikit.rdg.generator.RandomDataGenerator;
import io.github.frikit.rdg.junit.RdgExtension;
import io.github.frikit.rdg.junit.RdgSeed;

@ExtendWith(RdgExtension.class)
class CheckoutTest {

    @Test
    void acceptsTheCustomersEmail(RandomDataGenerator fake) {
        // A failure prints the seed and a command that replays this run.
        assertTrue(checkout.accepts(fake.email()));
    }

    @Test
    @RdgSeed(42L)
    void pinnedRun(RandomDataGenerator fake) {
        // Always the same values.
    }
}
```

The extension also injects a seeded `GeneratorConfig`. It leaves to JUnit an argument of a parameterized test, and
leaves a parameter to Spring exactly when Spring's `SpringExtension`, or a subclass of it, is registered for that
call and its own `supportsParameter` accepts the parameter, as it does for an `@Autowired GeneratorConfig`. The
extension reads the registration from `@ExtendWith` on the test class, its enclosing classes or the test method
(also through `@SpringBootTest` or `@RdgTest`), from a static `@RegisterExtension` field, and from an instance one
where JUnit has registered it, which is not everywhere once the instance that holds it exists: for example not in the
constructor of an instance that JUnit creates around a more deeply nested test. A constructor sees only the
registrations of its own class and the classes around it. A
`SpringExtension` registered through the service loader or with `@ExtendWith` on a field or a parameter is not seen,
and a parameter that Spring also resolves then fails with competing resolvers. The `RdgExtension` Javadoc gives the
full rule. A failing `@BeforeAll` or `@AfterAll` method, `PER_CLASS`
constructor or `@TestFactory` method reports its seed in the same way as a
failing test, and so does a dynamic test that throws. The `rdg.junit.recipe` and `rdg.junit.class-recipe` system
properties or JUnit configuration parameters, or the `RDG_JUNIT_RECIPE` and `RDG_JUNIT_CLASS_RECIPE` environment
variables, replay a failed run. The printed replay commands are written for `sh`, `bash` and `zsh`.

## Jackson

```java
import io.github.frikit.rdg.jackson.RdgJackson;

JsonMapper mapper = RdgJackson.newJsonMapper();
String jsonSchema = mapper.writeValueAsString(schema);
```

`RdgJackson.configure(JsonMapper.builder())` adds the module to a mapper you build yourself. Under Spring Boot 4, a
`RdgJacksonModule` bean is enough: Spring Boot registers every Jackson module bean.

The module writes a `Schema` and does not read one. The JSON Schema describes the shape of a row and carries no
providers, so it does not save a `Schema`: a schema built from the written document generates other values for the
same seed. Keep the code that builds the `Schema`, and its seed, to repeat the data.

## Spring Boot

```properties
rdg.seed=42
rdg.locale=en-US
rdg.clock=2026-01-01T00:00:00Z
rdg.object-max-depth=3
```

Every property is optional. `rdg.recipe` replays a recorded generation recipe and excludes the other generation
properties. Inject `GeneratorConfig`, `ProviderHub` or `RdgObjectFakerFactory`; `@RdgTest` starts a test context that
holds only these beans.

Every `ProviderHub.get(...)` call asks the provider's factory for a provider. A factory that builds a new one from
the configuration on every call, as the one of the built-in `person.email` does, restarts the seeded sequence when
`rdg.seed` is set, so `providers.get("person.email", Generator.class).generate()` returns the same value on every
call. A factory that an `RdgProviderCustomizer` registers decides this for itself: one that returns the same
generator on every call continues it. Look the provider up once and keep it in a field:

```java
private final Generator<?> emails = providers.get("person.email", Generator.class);

String email() {
    return emails.generate().toString();
}
```

## Build and verify locally

Ensure `java -version` reports Java 21+ before running the local checks.

```bash
./scripts/install_core.sh          # core at coreRevision, into Maven local
./scripts/pre_commit_check.sh      # the full gate; it runs install_core.sh too
./scripts/verify_examples_local.sh # the consumer examples against the locally published modules
```

`install_core.sh` builds core from the sibling checkout `../random-data-generator-core` when it has the commit, and
from GitHub otherwise; it never changes that checkout. `pre_commit_check.sh` runs formatting, Markdown, link and
documentation-fact checks, compilation, module boundaries, release SBOM validation, Javadoc, tests and the coverage
floor of each module. See [CONTRIBUTING.md](CONTRIBUTING.md) and [AGENTS.md](AGENTS.md).

## Versioning

These modules version on their own. The first release is 0.1.0: before 1.0.0 a minor release, such as 0.2.0, may
break public API and change seeded output, and the changelog lists each such change; a patch release, such as 0.1.1,
only fixes bugs. From 1.0.0 they follow Semantic Versioning: only a major release removes or breaks public API, and
minor and patch releases keep seeded output the same unless a fix restores a documented contract.
[VERSIONING.md](VERSIONING.md) defines the public API and the platform requirements; check the
[changelog](CHANGELOG.md) before upgrading.

## Getting help

- [GitHub Issues](https://github.com/frikit/random-data-generator-java/issues) for bug reports and feature requests
  in these modules; [core's issues](https://github.com/frikit/random-data-generator-core/issues) for generators and
  object generation

## License

[MIT](LICENSE)
