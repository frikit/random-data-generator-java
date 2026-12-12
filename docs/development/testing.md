# Testing and the gate

How these modules are tested, what `scripts/pre_commit_check.sh` runs, and what to do when a step fails. The rules
are in [CONTRIBUTING.md](../../CONTRIBUTING.md#code-quality-gates); the build files are the source of truth for their
values.

## Test sets

| Where | Framework | Runs | Purpose |
| --- | --- | --- | --- |
| `junit/src/test/java` | JUnit Jupiter, JUnit Platform Test Kit | `:junit:test` | The extension: seeding, injection, scopes, failure output and replay. |
| `jackson/src/test/java` | JUnit Jupiter | `:jackson:test` | The Jackson 3 module and mapper helpers. |
| `spring-boot-starter/src/test/java` | JUnit Jupiter, Spring Boot test | `:spring-boot-starter:test` | Property binding, the beans, recipe exclusivity, the configuration metadata and the `@RdgTest` slice. |
| `examples-e2e/src/test/java` | JUnit Jupiter | `:examples-e2e:test` | End-to-end form scenarios; no coverage floor. |
| `examples/` | each project's own | `scripts/verify_examples_local.sh` | Standalone Gradle, Maven and JPMS consumer builds against the modules published to Maven local. |

Java tests use JUnit Jupiter's own `Assertions`; there is no AssertJ. **jqwik is forbidden**; Kotest property tests
live in the Kotlin repository. Test classes end in `Test`, and pin and engine tests state their contract in class
Javadoc.

## Coverage

- Each published module has a JaCoCo line and branch floor (`coverageFloors` in the root `build.gradle.kts`). Raise
  a floor when you add tests; never lower one without a changelog entry. Reach a floor with tests through behaviour,
  not by excluding code.
- `jacocoTestCoverageVerification` fails when a module's tests left no execution data, so a floor cannot pass by
  running nothing.
- There is no 100% gate and no mutation testing here; both belong to core.

## Tests and the pinned core

Every test runs against the core release that `coreVersion` (`gradle.properties`) names, from Maven Central. While
`coreVersion` names a development build, it is core at `coreRevision`, which `scripts/install_core.sh` installs to
Maven local; the gate and CI run the script first. After you move core, as
[moving the pinned core](dependency-reproducibility.md#moving-the-pinned-core) describes, run the full gate and read
each failure against core's changelog:

- A pinned value that moved, as in `RdgExtensionFactoryPinEngineTest`, is a change of core's output. Re-pin it only
  when core lists the change, and list it in the changelog here.
- `RdgAutoConfigurationTest` fails when a core default no longer matches the default in the starter's
  `additional-spring-configuration-metadata.json`. Update the file, which users see in their IDE, and the changelog.
- A test that no longer compiles points at a core API change, which core's changelog names.

## Test patterns to reuse

| Pattern | Example | Use it when |
| --- | --- | --- |
| Engine test of a fixture class | `RdgExtensionEngineTest`, with `EngineTestSupport` | You test failure output, report entries or configuration errors. Fixtures are `@Disabled` nested classes that `EngineTestSupport` runs with the JUnit Platform Test Kit and that condition deactivated. |
| Pin test: exact values per seeding source | `RdgExtensionFactoryPinEngineTest` | You touch how a scope gets its seed. See [determinism](determinism-and-compatibility.md#how-to-check-that-you-changed-nothing). |
| Equivalence with core | `RdgExtensionTest` | You touch injection: the injected configuration or session must equal one built through core from the same seed. |
| Scopes | `RdgExtensionScopeEngineTest` | You touch class-level methods, constructors or sessions. |
| Failures outside a test | `RdgExtensionContainerFailureEngineTest` | You touch a callback that reports a failure which JUnit gives to a container or a dynamic test: each is reported once, and its printed command replays it. |
| Replay commands | `RdgExtensionReplayEngineTest`, `JunitReplayExampleTest` | You touch the printed commands or the `rdg.junit.*` settings. |
| Parameters of other resolvers | `RdgExtensionParameterOwnershipEngineTest`, and `RdgExtensionBesideSpringTest` in the starter | You touch `supportsParameter`. The types under `junit/src/test/java/org/springframework` and `jakarta` are stand-ins with Spring's names, because the module has no Spring dependency. The starter's test runs the extension beside Spring's own `SpringExtension`, with the JUnit module on its test class path only. |
| Pasted replay commands | `RdgExtensionPastedReplayEngineTest` | You touch the text of a printed command: the test runs the line through `/bin/sh` and replays with the environment and arguments that the command received. |
| Context runner | `RdgAutoConfigurationTest`, `RdgRecipeExclusivityTest` | You add or change a property; `ApplicationContextRunner` also shows startup failures. |
| Full context and slice | `RdgFullContextTest`, `RdgTestSliceTest`, `RdgTestImportTest` | You touch the beans or `@RdgTest`. |
| Mapper output | `RdgJacksonTest` | You touch the Jackson module. |

## The gate

`./scripts/pre_commit_check.sh` needs `JAVA_HOME` set to a JDK 21 or later. In order, it:

1. checks the JDK (`scripts/require_java21.sh`);
2. installs core at `coreRevision` (`scripts/install_core.sh`) while `coreVersion` names a development build; the
   script does nothing for a release, or when Maven local already holds the build;
3. **rewrites** formatting with `spotlessApply` and `spotlessMarkdownApply`, then checks both;
4. checks Markdown links (`verify_markdown_links.sh`), documentation facts (`verify_documentation_facts.sh`) and
   pinned build inputs (`verify_build_input_pins.sh`);
5. compiles main and test code, then checks module boundaries (`verify_module_boundaries.sh`);
6. runs the public API check (`checkApiCompatibility`), which downloads the baseline jars, or skips it while
   `apiBaselineVersion` is empty, and then checks the check itself against a baseline published to a temporary
   repository (`verify_api_compatibility_check.sh`);
7. generates and validates the release SBOMs (`verifyReleaseSboms`);
8. builds the Javadoc of the published modules;
9. runs every test, forced to rerun;
10. verifies the coverage floors, prints the coverage table, and only then fails if a module is under its floor.

`--fast` skips the SBOMs and the self-test of the API check, and reuses up-to-date test results. It still installs a
core development build if `coreVersion` names one, and rewrites formatting. Use it while iterating; run the full gate
before every commit.

CI (`.github/workflows/continuous-integration-workflow.yml`) runs the same checks split into jobs: the build with the
tests and coverage on Java 17, 21 and 25 (the Java 25 job starts without a Gradle cache), the API check with
its self-test, and the consumer examples. Each job runs `scripts/install_core.sh`, which builds a core development
build from a clone of GitHub when `coreVersion` names one.

## When the gate fails

| Step | Usual cause | Fix |
| --- | --- | --- |
| JDK check | `JAVA_HOME` is not JDK 21+ | Point `JAVA_HOME` at a JDK 21 or later. |
| Core install (development build only) | `coreVersion` is not `<X.Y.Z>-dev.` (for example `0.2.0-dev.`) plus the first 12 characters of `coreRevision`, the commit is not on core's `main`, or core's own build failed | Fix the two properties together; push the core commit to core's `main` first. |
| Gradle stops: Maven local has no core built from `coreRevision` (development build only) | The core jar is missing or was installed some other way | Run `./scripts/install_core.sh`; `RDG_CORE_REINSTALL=1` rebuilds it. |
| Formatting | Unformatted code or docs | The gate already rewrote it; review and commit the result. |
| Markdown links | A relative link to a file that does not exist | Fix the path. Anchors are not checked, so check them by eye. |
| Documentation facts | A fact in `gradle.properties` (versions, modules, the core version) no longer matches the docs or the examples' defaults, the configuration metadata names a property that `RdgProperties` does not bind, or a development guide names a path or test class that does not exist | Update the fact and every file the script names together. Read the script's message; it names the file. |
| Build input pins | A plugin or action without a pinned version or checksum | Pin it; see [dependency reproducibility](dependency-reproducibility.md). |
| Dependency verification | A new artifact has no checksum in `gradle/verification-metadata.xml` | Run `scripts/update_verification_metadata.sh` and review the diff. |
| Compilation | Java 18+ API in a module, or a core API that changed with the new core | Use Java 17 API; follow core's changelog. |
| Module boundaries | A package in two published jars, or in a jar and core | Keep each package in one module. |
| API check | A removed or changed public declaration | Restore it, or follow [removing or changing API](determinism-and-compatibility.md#removing-or-changing-api). |
| Self-test of the API check | A change to the check in `build.gradle.kts` that alters what it prints or accepts, or a dependency of the check without a checksum | Read the `FAIL:` line and the check output below it; keep the script's expected messages and the check in step, as the [release runbook](../release-runbook.md#public-api-compatibility) describes. |
| Javadoc | A doclint error: a broken `{@link}`, bad HTML, or a wrong `@param` | Fix the reference or markup. Document new public API anyway. |
| Tests | A behaviour change, or a pinned value that moved | A moved pin is a finding: see [determinism](determinism-and-compatibility.md). |
| Coverage | A module under its line or branch floor | Test the new code through behaviour; remove code that no input can reach. |
