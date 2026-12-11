# Architecture

A map of the code for contributors who are about to change it. It names the types that matter and where they live,
so you can find the closest existing example before you write anything. Paths are relative to the repository root.

## Modules

| Module | Artifact | Package | JPMS name |
| --- | --- | --- | --- |
| `junit` | `random-data-generator-junit` | `io.github.frikit.rdg.junit` | `io.github.frikit.rdg.junit` |
| `jackson` | `random-data-generator-jackson` | `io.github.frikit.rdg.jackson` | `io.github.frikit.rdg.jackson` |
| `spring-boot-starter` | `random-data-generator-spring-boot-starter` | `io.github.frikit.rdg.spring` | `io.github.frikit.rdg.spring.boot.starter` |
| `examples-e2e` | not published | `io.github.frikit.rdg.examples.e2e` | none |

The published modules are listed in `publishedModules` in `gradle.properties`. That list drives publishing, SBOMs,
the API check, the coverage floors, the module-boundary check and `scripts/verify_examples_local.sh`, and the root
`build.gradle.kts` fails when `integrationApiPackages` or `coverageFloors` does not list exactly those modules. Adding
a published module needs the owner's approval.

No module has a `module-info.java`. Each jar is an automatic module whose `Automatic-Module-Name` is set in
`buildSrc/src/main/kotlin/rdg-publishing-conventions.gradle.kts`, which also holds the POM of each module. The
starter's JPMS name differs from its package, so keep both as they are.

## How the modules use core

Every published module depends on `random-data-generator-core` through its `api` configuration, at `coreVersion`
from `gradle.properties`, so users receive core with it. The modules call only the packages that core's module
descriptor exports, never `io.github.frikit.rdg.internal`. What a module needs from core that core does not offer is
a change to core first.

The core jar comes from Maven Central. Only while `coreVersion` names a development build does it come from Maven
local: `scripts/install_core.sh` builds the commit that `coreRevision` names, and `settings.gradle.kts` refuses any
other jar. [Dependency reproducibility](dependency-reproducibility.md#moving-the-pinned-core) describes both.

## junit

`junit/src/main/java/io/github/frikit/rdg/junit/` holds two public types.

- **`RdgExtension`** implements `BeforeEachCallback`, `ParameterResolver`, `TestWatcher`,
  `LifecycleMethodExecutionExceptionHandler` and `InvocationInterceptor`. It resolves parameters of type
  `RandomDataGenerator`, `GeneratorConfig` and `GeneratorConfig.Builder`, all seeded with the test's seed.
  `supportsParameter` declines a parameter of those types that Spring resolves or that takes an argument of a
  parameterized test or class, because JUnit fails a parameter that two resolvers support. JUnit gives an
  extension no list of the extensions of a test, so `springExtensions` reads from the test's declarations which
  Spring extensions JUnit registered for the call (`@ExtendWith` on the class chain or the test method, a static
  `@RegisterExtension` field, an instance one whose instance is among the context's test instances or, for the constructor of the test's own
  nested class, one of an enclosing class), and
  `resolvedBySpring` asks each of them, the field's value or a new instance of the declared class, through JUnit's
  `ParameterResolver` interface. It finds that class and JUnit's `ParameterInfo` by name, so the module depends on
  neither. A parameter is given up only when both hold: giving one up in a test without Spring leaves it without
  a resolver.
- **`@RdgSeed`** pins a numeric or a text seed on a method or a class, and is meta-annotated with
  `@ExtendWith(RdgExtension.class)`, so it registers the extension on its own.

Inside the extension:

- **Two scopes.** A test method, and the constructor of its class under the default lifecycle, share one
  configuration. `@BeforeAll` and `@AfterAll` methods, constructors under `@TestInstance(PER_CLASS)`, `@MethodSource`
  factories and the invocation callbacks of a `@ParameterizedClass` share a class-scoped configuration instead
  (`scopeContext`).
- **State per context.** The configuration and the session of a context are kept in the JUnit store under keys that
  hold that context's unique ID (`ContextKey`, `SessionKey`), because stores are hierarchical and a shared key would
  let a test reuse its class's configuration. Every `RandomDataGenerator` parameter of one test is the same session.
- **Settings.** `configuredValue` reads each `rdg.junit.*` setting as a JUnit configuration parameter, then a system
  property, then the `RDG_JUNIT_*` environment variable.
- **Failure output.** `testFailed` publishes the report entries `rdg.seed` and `rdg.recipe` and prints the seed, the
  clock source, the class-scoped seeds and copyable Gradle and Maven replay commands to `System.err`.
- **Failures that are not a failed test.** JUnit calls `TestWatcher` for tests only, so the other callbacks report
  what it never sees, through the same `report` method: the exception handlers for `@BeforeAll` and `@AfterAll`
  methods, and the interceptors for a `PER_CLASS` constructor, a `@TestFactory` method and a dynamic test, whose
  seed is its `@TestFactory` method's. An exception that a callback sees is not yet a failure, because a handler
  that JUnit calls later can consume it or turn it into an abort, and an abort can still become a failure, because such
  a handler can wrap it in one; the extension keeps both and lets the outcome of the context decide. A dynamic test is the one case where nothing
  shows the outcome later: no `TestWatcher` call, no handler, and a context that never holds the exception. Its
  report is made when it throws and says `threw an exception`, not `failed`, because an outer interceptor can
  still consume the exception. The other callbacks
  keep their report in the store of the class or of the `@TestFactory` method (`ObservedFailures`), and
  it is made when JUnit closes that context and the context still holds a failure. The report is that of the
  exception which the failure is or holds as a cause or a suppressed exception; a failure that holds none of the
  exceptions seen is reported for the class without naming a method. Nothing shows an extension how
  a `@MethodSource` factory ended, so it is not reported. `RdgExtensionContainerFailureEngineTest` covers each of
  them, and the class Javadoc lists the failures that no callback shows.

## jackson

`RdgJacksonModule` is a Jackson 3 (`tools.jackson`) `SimpleModule` named `random-data-generator-jackson`. It
serializes a core `Schema` as the document of `Schema.toJsonSchema()`, which it writes with a private mapper of
Jackson's defaults that includes every value, so that no inclusion rule of the user's mapper drops a member of the
document; only that mapper's `ORDER_MAP_ENTRIES_BY_KEYS` is followed. `RdgJackson.configure(builder)` adds the module
to a mapper builder, and `RdgJackson.newJsonMapper()` builds a mapper with it. Jackson 3 mappers are immutable, so the
module is added while a mapper is built; Spring Boot 4 registers every Jackson module bean. There is no Jackson 2
support. Jackson 3 databind brings the 2.x `jackson-annotations` itself; `gradle/libs.versions.toml` explains why it
is not declared.

## spring-boot-starter

`spring-boot-starter/src/main/java/io/github/frikit/rdg/spring/` holds:

- **`RdgAutoConfiguration`**, listed in
  `spring-boot-starter/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`.
  It registers the beans `generatorConfig`, `providerHub` and `rdgObjectFakerFactory`, each
  `@ConditionalOnMissingBean`, so an application can replace any of them. `providerHub` applies every
  `RdgProviderCustomizer` bean in order before the hub is published.
- **`RdgProperties`**, bound from `rdg.*`. The starter builds its `GeneratorConfig` from the properties that are set
  and leaves every other setting at core's default.
- **`rdg.recipe`**, which is exclusive: `explicitlySetRecipeProperties` lists every property that a recipe already
  records, and startup fails when one of them is set next to it. A new property that the recipe records belongs in
  that list. A seed-owned configuration logs its effective recipe at `INFO`.
- **`@RdgTest`**, a test slice that imports only `RdgAutoConfiguration`. `RdgTypeExcludeFilter` keeps the
  application's scanned components out of it. The Spring Boot test stack and the JUnit API are `compileOnly`, so they
  stay out of the POM; `apiCompileOnlyDependencies` in the root `build.gradle.kts` gives them to japicmp.

The configuration metadata that IDEs read is generated from `RdgProperties` by the configuration processor and merged
with `spring-boot-starter/src/main/resources/META-INF/additional-spring-configuration-metadata.json`, which gives each
property its description and, where core has one, its default. `RdgAutoConfigurationTest` checks that the generated
metadata lists every property and that the defaults match core's.

## examples-e2e

Form scenarios that fill records with one core `ObjectFaker` call and write them with `RdgJackson.newJsonMapper()`.
It is not published and has no coverage floor; its tests run with every other test. See
[its README](../../examples-e2e/README.md).

## Things that surprise newcomers

- The class-scoped configuration of a test class is independent of every test's seed, so a method-level `@RdgSeed`
  on a parameterized test pins its invocations but not the arguments of its `@MethodSource` factory.
- An unpinned test draws its seed from a `java.util.Random` shared by the whole JVM; only the reported seed replays it.
- The JUnit settings are read in the test JVM. `./gradlew test -Dname=value` sets a property on the Gradle JVM
  only, which is why the printed Gradle command uses environment variables.
- `@RdgTest` does not load the application's `@Service` or `@Component` classes; a test adds them with `@Import`.
