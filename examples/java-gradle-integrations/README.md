# Java Gradle Integration Modules Example

This example verifies that the locally published integration artifacts are consumable from a clean Gradle build:

- `io.github.frikit:random-data-generator-jackson` — on Jackson 3 (`tools.jackson`), `RdgJackson.newJsonMapper()`
  writes a `Schema` as JSON Schema, and a mapper built with `RdgJackson.configure(JsonMapper.builder())`
  writes a generated row, whose `java.time` order date is ISO-8601 text
- `io.github.frikit:random-data-generator-spring-boot-starter` — the auto-configured `GeneratorConfig`, `ProviderHub`
  and `RdgObjectFakerFactory`, and `rdg.*` properties (seed, locale, clock and its zone, object
  depth, collection sizes, and a safety policy) bound into the `GeneratorConfig`
- `io.github.frikit:random-data-generator-junit` — `JunitReplayExampleTest` runs unpinned failing tests, copies the
  replay values from the printed Gradle command, and replays each run to the same generated data:
  - a test: `RDG_JUNIT_RECIPE=base64:... ./gradlew test --tests ... --rerun`;
  - a `@ParameterizedTest` whose `@MethodSource` factory generates its arguments from the class-scoped
    configuration, which the command restores too:
    `RDG_JUNIT_CLASS_RECIPE='...=base64:...' RDG_JUNIT_RECIPE=base64:... ./gradlew test --tests ... --rerun`

It is executed by `../../scripts/verify_examples_local.sh` after the repository modules are published to Maven local.

```bash
../../gradlew -p . -PrdgVersion=0.1.0-SNAPSHOT test
```
