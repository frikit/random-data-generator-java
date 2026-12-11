# Contributing to random-data-generator-java

This repository holds the JUnit, Jackson 3 and Spring Boot integrations of random-data-generator. This document
describes the workflow and requirements for contributing.

Before changing code, read the development guides: [architecture](docs/development/architecture.md),
[determinism and compatibility](docs/development/determinism-and-compatibility.md),
[testing and the gate](docs/development/testing.md) and
[dependency reproducibility](docs/development/dependency-reproducibility.md). The rules in [AGENTS.md](AGENTS.md)
apply to every change.

Generators, configuration, seeding, recipes and object generation live in
[random-data-generator-core](https://github.com/frikit/random-data-generator-core). A change that needs new or
different core behaviour is a pull request to core first; this repository then moves `coreVersion` to the core release
that has it, as [moving the pinned core](docs/development/dependency-reproducibility.md#moving-the-pinned-core)
describes.

## Prerequisites

- **Java 21** (Temurin recommended) to build
- The included Gradle wrapper
- `git`, and network access to Maven Central
- Maven (`mvn`) to run the consumer examples

Verify your setup:

```bash
java -version   # must report 21+
./gradlew --version
```

The build takes random-data-generator-core from Maven Central, at the release that `coreVersion` in
`gradle.properties` names. Only while `coreVersion` names a development build does it use the core commit that
`coreRevision` names: `./scripts/install_core.sh` then builds that commit, from a sibling checkout or GitHub, and
installs it to Maven local, and the build stops with a message when it is missing. The pre-commit gate and CI run the
script themselves; for a release it does nothing. The build, the script and `scripts/verify_module_boundaries.sh`
look for a development build in the default Maven local repository, `~/.m2/repository`, so a `-Dmaven.repo.local`
option or a `<localRepository>` in `~/.m2/settings.xml` that moves it is not supported.

The published modules run on Java 17 or later, so their main and test code keeps to the Java 17 API and language:
the JDK 21 build compiles them with `--release 17`, which rejects anything newer, and CI runs their tests on Java 17,
21 and 25.

## Development workflow

1. **Fork** the repository and clone your fork.
2. **Create a branch** from `main` for your change.
3. **Make your changes** — keep commits focused and atomic.
4. **Run the pre-commit checks** before pushing:

   ```bash
   ./scripts/pre_commit_check.sh
   ```

   The full gate installs core when `coreVersion` names a development build, applies formatting and license headers, then verifies formatting,
   Markdown formatting and links, documentation facts, pinned build inputs, compilation, module boundaries, public
   API compatibility, release SBOMs, Javadoc, all tests (forced to rerun), and the coverage floor of each module.

   While iterating, `./scripts/pre_commit_check.sh --fast` runs the same steps, but reuses up-to-date test
   results and skips SBOM validation. Run the full gate before pushing.

5. **Open a pull request** against `main`.

## Code quality gates

- **Coverage**: each published module generates JaCoCo reports in `<module>/build/reports/jacoco/test` and enforces
  a line and a branch floor (`coverageFloors` in the root `build.gradle.kts`, carried over from kRandom 4.1.0). The
  gate prints each module's coverage. Raise a floor when you add tests; never lower one without a changelog entry
  that explains why. New code still needs behaviour tests.
- **Public API compatibility**: a release keeps the public API that [VERSIONING.md](VERSIONING.md) defines, except a
  major release from 1.0.0, or a minor release such as 0.2.0 before it, which lists each break. Once
  `apiBaselineVersion` names a release, `./gradlew checkApiCompatibility` compares each jar with that release on Maven
  Central using japicmp. Additions pass; a removed or incompatibly changed declaration fails, one line per
  declaration. `check` and the pre-commit
  gate run it, and the gate also runs `scripts/verify_api_compatibility_check.sh`, which shows on a baseline of its
  own that the check reports a break. To retire API, deprecate it; see
  [Public API compatibility](docs/release-runbook.md#public-api-compatibility).
- **Module boundaries**: `scripts/verify_module_boundaries.sh` requires a unique JPMS module name for every published
  jar and rejects a package split across these jars and random-data-generator-core.
- **Release SBOMs**: `./gradlew verifyReleaseSboms` generates and validates the CycloneDX JSON and XML SBOM of every
  published module.
- **Documentation**: the pre-commit gate and CI check Markdown formatting, repository links, and the version and
  module facts in `gradle.properties`.
- **Dependency integrity**: dependencies resolve against reviewed SHA-256 checksums in
  `gradle/verification-metadata.xml`, which trusts no artifact without one; only while `coreVersion` names a core
  development build does a trust entry cover the builds that `scripts/install_core.sh` makes. See [dependency reproducibility](docs/development/dependency-reproducibility.md)
  for updating it, including for Dependabot pull requests.
- **Formatting**: Spotless formats Java with [Palantir Java Format](https://github.com/palantir/palantir-java-format)
  and Gradle scripts with [ktlint](https://pinterest.github.io/ktlint/), and applies the MIT license header from
  `LICENSE_HEADER`; `.editorconfig` carries the shared indentation and line length. Run `./gradlew spotlessApply`
  before committing. `spotlessCheck` is part of `check`, so the pre-commit gate and CI reject unformatted code.
- **Tests**: all tests must pass. The modules use JUnit Jupiter.

CI runs the tests on Java 17, 21 and 25, reports the public API check in a job of its own, and runs every consumer
example against the locally published modules.

## Maintenance tools

These scripts are run by hand; only `install_core.sh` is also part of the pre-commit gate.

- `scripts/install_core.sh` installs core at `coreRevision` to Maven local while `coreVersion` names a development
  build, and does nothing for a release; `RDG_CORE_DIR` names another core checkout, and `RDG_CORE_REINSTALL=1`
  rebuilds it.
- `scripts/update_verification_metadata.sh` records checksums for the CI and pre-commit task graphs after a
  dependency update.
- `scripts/fix_dependabot_pr.sh <pull-request-number>` runs that update for a Dependabot branch in a temporary
  worktree under the JDKs in `RDG_METADATA_JDKS` and commits the result; see
  [dependency reproducibility](docs/development/dependency-reproducibility.md).
- `scripts/upgrade_latest_gradle.sh` moves the Gradle wrapper to the latest release with its pinned distribution
  checksum; Dependabot normally proposes wrapper updates.
- `scripts/verify_examples_local.sh` publishes the modules to Maven local and runs the consumer examples.
- `scripts/verify_release_rehearsal.sh` and `scripts/verify_examples_central.sh` are release steps described in the
  [release runbook](docs/release-runbook.md).

## What makes a good contribution

- **Bug fixes** with a reproducing test case.
- **Integration features**, such as a Spring Boot property for a core setting or a JUnit setting for replay, with
  tests through public API.
- **Documentation improvements.** The user guides of these modules are part of the family documentation site in
  random-data-generator-core, so changes to them go there.

## Pull request guidelines

- Keep PRs focused on a single concern.
- Include tests for new functionality.
- Update relevant documentation if the public API changes.
- Describe user-visible changes, including added and deprecated API, in the `Unreleased` section of
  [CHANGELOG.md](CHANGELOG.md).
- Ensure the full `./scripts/pre_commit_check.sh` (without `--fast`) passes locally before requesting review.
- Write a clear PR description explaining *what* and *why*.

## Reporting issues

Use [GitHub Issues](https://github.com/frikit/random-data-generator-java/issues) for bug reports and feature requests
in these modules, and [core's issues](https://github.com/frikit/random-data-generator-core/issues) for generators and
object generation. Include:

- Java version and OS
- The JUnit, Jackson or Spring Boot version
- Minimal reproducing code or test case
- Expected vs. actual behaviour

## License

By contributing, you agree that your contributions will be licensed under the [MIT License](LICENSE).
