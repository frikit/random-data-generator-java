# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

### Changed

- `random-data-generator-jackson` builds against, and its POM depends on, Jackson 3.3.1 (was 3.3.0).
- `random-data-generator-spring-boot-starter` builds against, and its POM depends on, Spring Boot 4.2.1 (was 4.2.0).

## [0.2.0] - 2026-12-12

### Changed

- Nothing a user can notice: the public API, the seeded output and the published jars' code are the same as in
  0.1.0. Only the build checks and the documentation changed.
- The modules build against random-data-generator-core 0.2.0 (`io.github.frikit:random-data-generator-core:0.2.0`)
  from Maven Central, whose public API and seeded output are the same as in 0.1.0.

## [0.1.0] - 2026-12-11

### Added

- `scripts/verify_api_compatibility_check.sh` tests the public API check, as core's does: it publishes the modules
  as a throwaway baseline to a temporary repository and checks that an unchanged API passes, that a removed class and
  a changed JPMS module name fail, and that only the listed breaks of a `0.N.0` or major development line are
  accepted. The full pre-commit gate runs it.

### Changed

- The first release is 0.1.0, not 1.0.0: [VERSIONING.md](VERSIONING.md) describes what a 0.x release promises. Before
  1.0.0 a minor release, such as 0.2.0, may break public API and change seeded output, and a patch release only
  fixes bugs.
- The modules build against random-data-generator-core 0.1.0 (`io.github.frikit:random-data-generator-core:0.1.0`)
  from Maven Central, which changes seeded values before 1.0.0: every derived seed passes through the SplitMix64 finalizer after its FNV-1a 64
  hash, so `@RdgSeed(text = …)` derives another numeric seed (`fnv1a64-splitmix64-v1`, was `fnv1a64-v1`), and every
  value drawn from a derived stream, such as each member of a generated object or of a Jackson payload, takes another
  value for the same seed. A
  recipe is `rdg-recipe/v4`; a `v3` recipe is rejected and must be recorded again. Core also changes generated
  objects: a `LocalDate`, `Year` or `YearMonth` under `@Past`, `@Future` and their
  `OrPresent` forms spreads over ten years instead of sitting next to the clock, a bounded `BigDecimal` keeps the
  scale of its bounds, and emails and company domains derived from names are romanized. Objects that a test, a
  Jackson payload or the starter generate with such fields take other values for the same seed; the
  [core changelog](https://github.com/frikit/random-data-generator-core/blob/main/CHANGELOG.md) lists them.
- random-data-generator-java starts from the kRandom 4.1.0 integration modules (`io.github.frikit:krandom-junit`,
  `krandom-jackson` and `krandom-spring-boot-starter`), whose history is in the
  [kRandom changelog](https://github.com/frikit/krandom/blob/main/CHANGELOG.md). They are published as
  `io.github.frikit:random-data-generator-junit`, `random-data-generator-jackson` and
  `random-data-generator-spring-boot-starter`, and build on `io.github.frikit:random-data-generator-core`, whose
  changes are in the [core changelog](https://github.com/frikit/random-data-generator-core/blob/main/CHANGELOG.md).
- Renamed packages and automatic modules: `io.github.frikit.krandom.junit`, `.jackson` and `.spring` are
  `io.github.frikit.rdg.junit`, `.jackson` and `.spring`; the automatic module names are
  `io.github.frikit.rdg.junit`, `io.github.frikit.rdg.jackson` and `io.github.frikit.rdg.spring.boot.starter`.
- Renamed types: every `Krandom…` type takes the `Rdg` prefix. `KrandomExtension` and `@KrandomSeed` are
  `RdgExtension` and `@RdgSeed`; `KrandomJackson` and `KrandomJacksonModule` are `RdgJackson` and
  `RdgJacksonModule`, whose Jackson module name is `random-data-generator-jackson`; `KrandomAutoConfiguration`,
  `KrandomProperties`, `KrandomObjectFakerFactory`, `KrandomProviderCustomizer`, `KrandomTypeExcludeFilter` and
  `@KrandomTest` are `RdgAutoConfiguration`, `RdgProperties`, `RdgObjectFakerFactory`, `RdgProviderCustomizer`,
  `RdgTypeExcludeFilter` and `@RdgTest`. Core's facade `Krandom` is `RandomDataGenerator`.
- Renamed settings: the Spring Boot properties `krandom.*` are `rdg.*`, and the `krandomObjectFakerFactory` bean is
  `rdgObjectFakerFactory`. The JUnit settings `krandom.junit.recipe`, `krandom.junit.seed`,
  `krandom.junit.class-recipe`, `krandom.junit.snapshot-clock` and `krandom.junit.redact-invocation-names` are
  `rdg.junit.*`, their environment variables `KRANDOM_JUNIT_*` are `RDG_JUNIT_*`, and the report entries
  `krandom.seed` and `krandom.recipe` are `rdg.seed` and `rdg.recipe`. Messages start with `random-data-generator:`
  instead of `krandom:`.
- No bill of materials covers these modules: kRandom's `krandom-bom` listed them, and `random-data-generator-bom`
  lists only core, so declare each module's version.
- A seed gives the JUnit extension and the starter the same generator and `RandomDataGenerator` values as in kRandom
  4.1.0; generated objects follow core, whose changelog lists where they differ.
- A kRandom recipe (format `krandom-recipe`) in `rdg.recipe`, `rdg.junit.recipe` or `rdg.junit.class-recipe` is a
  configuration error with core's message, which says it replays only with the kRandom release that wrote it.

- The Javadoc of the starter's `providerHub` bean and the README say that a `ProviderHub.get(...)` call of a
  provider whose factory builds a new one from the configuration, such as the built-in `person.email`, restarts the
  seeded sequence, so with `rdg.seed` set a lookup per value returns the same value every time, and that a provider
  kept in a field gives the sequence of the seed. A provider that an `RdgProviderCustomizer` registers follows its
  own factory. The behaviour is unchanged.
- The Javadoc of `RdgJacksonModule` and the README say that the module writes a `Schema` and does not read one, and
  that the written JSON Schema describes the shape of a row without the providers, so it does not save a `Schema`.
  The behaviour is unchanged.
- `VERSIONING.md` says which versions of JUnit, Jackson and Spring Boot a release is built and tested against, that
  earlier versions of the same major lines are untested, and that a build on the BOM of an earlier Spring Boot 4 has
  to enforce that BOM (`enforcedPlatform(...)` in Gradle) to avoid a Spring Boot of mixed versions.

### Removed

- **Breaking, before 1.0.0:** the Spring Boot properties `krandom.advancing-convenience-streams`,
  `krandom.strict-math-gaussian`, `krandom.object-reseed-built-in-randomizers` and `krandom.german-street-layout`,
  with their `KrandomProperties` accessors, because core removed the settings they set: their 4.x behaviour is the
  only one.

### Fixed

- The JUnit extension reports the seed of failures that JUnit does not report as a failed test, which until now
  printed nothing and published no report entry: a failing `@BeforeAll` or `@AfterAll` method and a failing
  `PER_CLASS` constructor report the class-scoped seed, with replay commands that set only
  `RDG_JUNIT_CLASS_RECIPE` or `rdg.junit.class-recipe`; a failing `@TestFactory` method, its constructor and its
  `@BeforeEach` and `@AfterEach` methods, and a dynamic test that throws report the seed of the `@TestFactory`
  method. A dynamic test is named `'<factory method> [<position>]'`, or by its display name with
  `rdg.junit.redact-invocation-names=false`. JUnit shows an extension that a dynamic test threw and not how it
  ended, so its report says `threw an exception with seed` and is also printed when the interceptor of an
  extension registered before `RdgExtension` consumes the exception. Everywhere else only a failure is reported:
  an exception that another
  `LifecycleMethodExecutionExceptionHandler` consumes or turns into an abort prints nothing, and an abort that
  another extension turns into a failure of the class or of the `@TestFactory` method is reported. The report names the
  method whose exception the class failed with; a class that fails with another exception after one of its
  methods threw is reported as `'<class>' failed with class-scoped seed <seed>`, without a method. `RdgExtension` now
  also implements `LifecycleMethodExecutionExceptionHandler` and `InvocationInterceptor`. The Javadoc of
  `RdgExtension` lists the four failures that JUnit shows to no extension, among them a failing `@MethodSource`
  factory, which still reports nothing.
- The starter's startup failure for an invalid bound names the `rdg.*` properties and both values, and says which
  value is a default: `rdg.min-string-length=25` alone now fails with "Invalid rdg.min-string-length=25 and
  rdg.max-string-length=20 (the default, as the property is not set)" in front of the reason. Before, the message
  was about a maximum that the configuration did not set and named no property. An invalid
  `rdg.object-max-depth` or `rdg.object-null-probability` names its property in the same way.
- `RdgJacksonModule` writes the JSON Schema of a `Schema` whole under every inclusion rule of the mapper. Before, a
  mapper with `JsonInclude.Include.NON_EMPTY` dropped the `{}` of a property without metadata, and one with
  `NON_NULL` or `NON_DEFAULT` dropped `null` and default members, while `required` still listed the property and
  `additionalProperties` was `false`, so the written schema rejected the rows of its own `Schema`. This holds for
  the schemas inside every value of a provider's metadata too, such as the alternatives of an `anyOf` in a list,
  a set, an array, an `Optional`, a record, a bean or a Jackson tree, however they are nested, for an inclusion
  rule set for a type as well, and under `SerializationFeature.WRITE_EMPTY_JSON_ARRAYS` or
  `JsonNodeFeature.WRITE_NULL_PROPERTIES` turned off. The module writes the document with a mapper of its own
  that has Jackson's defaults and follows only `SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS` of the mapper, so
  a serializer, module or setting of the mapper no longer applies to a value inside the document: a
  `LocalDate` in the metadata, for example, is written as Jackson writes it by default. The output of a mapper
  with Jackson's defaults is unchanged.
- `RdgExtension` resolves only the parameters that are its own. A `RandomDataGenerator`, `GeneratorConfig` or
  `GeneratorConfig.Builder` parameter that Spring's `SpringExtension` resolves, or that takes an argument of a
  `@ParameterizedTest` or of a `@ParameterizedClass` constructor, is left to Spring or to JUnit. Before, such a
  test failed with "Discovered multiple competing ParameterResolvers". Where the `SpringExtension` or a subclass
  of it is registered for the call (with `@ExtendWith` on the class, an enclosing class or the test method, for
  example through `@SpringBootTest`, in a static `@RegisterExtension` field of any declared type, or in an
  instance one where JUnit has registered it, which under `@TestInstance(PER_CLASS)` includes static `@BeforeAll`,
  `@AfterAll` and factory methods and, under the default lifecycle, excludes the constructor of an instance that
  JUnit creates around a test nested deeper; the `RdgExtension` Javadoc gives the full rule) the extension asks the registered extension's own `supportsParameter`, so it
  follows Spring for `@Autowired`, `@Qualifier`, `@Value` and bean overrides such as `@MockitoBean` on a
  parameter and for every constructor that Spring autowires, and follows a subclass that overrides the method. A
  constructor sees the registrations of its own class and of the classes around it, not those of a `@Nested`
  class inside it. Everywhere else it resolves every parameter of its types as before, whatever annotations the
  parameter carries; a `SpringExtension` registered through the service loader or with `@ExtendWith` on a field
  or a parameter is not seen, and such a test still fails with competing resolvers. The parameters beside Spring's
  still come from the extension, so a test can take the application's `@Autowired GeneratorConfig` and its own
  seeded `RandomDataGenerator`.
- A printed replay command replays the failing run where it is pasted, also when the environment of that run has
  `RDG_JUNIT_SEED`: the Gradle and the Maven command then start with `env -u RDG_JUNIT_SEED`. Before, the recipe
  that the command set beside that seed was a configuration error. A run that took its seed from the
  `rdg.junit.seed` setting, which no command line can remove, names that setting as the one to remove, and its
  commands clear an `RDG_JUNIT_SEED` that the setting took precedence over. The failure output now also says that
  its commands are written for `sh`, `bash` and `zsh`.
- The JUnit extension's failure line writes the seed in ASCII digits under every default locale. Under a locale
  with other digits, such as `ar-EG`, it printed `@RdgSeed(٤٢L)`, which is not a Java literal.
- A change to the starter's `additional-spring-configuration-metadata.json` now recompiles the module, so the
  generated configuration metadata never keeps a property that the file no longer lists.

[Unreleased]: https://github.com/frikit/random-data-generator-java/compare/v0.2.0...HEAD
[0.2.0]: https://github.com/frikit/random-data-generator-java/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/frikit/random-data-generator-java/releases/tag/v0.1.0
