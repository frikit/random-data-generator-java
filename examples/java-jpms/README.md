# Java JPMS consumers

This Gradle composite verifies that Java 21 named modules can require the integration modules that this
repository publishes, against the locally published artifacts.

`jackson-consumer` and `junit-consumer` are named modules that require the `io.github.frikit.rdg.jackson` and
`io.github.frikit.rdg.junit` automatic modules. Because automatic modules declare no dependencies, each consumer
states the transitive requirements (`io.github.frikit.rdg`, Jackson 3's `tools.jackson.databind`,
`org.junit.jupiter.api`) explicitly. The Spring Boot starter is classpath-first; its automatic module name is
verified by `scripts/verify_module_boundaries.sh`. The core's own named-module contracts (qualified `opens` for
object generation) are verified in random-data-generator-core.

Run it through `../../scripts/verify_examples_local.sh`, or after publishing the requested version to Maven local:

```bash
../../gradlew -PrdgVersion=1.0.0-SNAPSHOT verifyJpms
```
