# Documentation Map

This directory contains the maintainer documentation of random-data-generator-java. Released history is kept in Git,
release tags and the [changelog](../CHANGELOG.md).

## Use the modules

The user guides are part of the family documentation site in random-data-generator-core:

- [JUnit extension](https://frikit.github.io/random-data-generator-core/guides/junit-extension/)
- [Jackson integration](https://frikit.github.io/random-data-generator-core/guides/jackson-integration/)
- [Spring Boot starter](https://frikit.github.io/random-data-generator-core/guides/spring-boot-starter/)

[README.md](../README.md) shows each module in short, [VERSIONING.md](../VERSIONING.md) says what users are
promised, and [the examples](../examples/README.md) are standalone consumer builds.

## Release

- [Release runbook](release-runbook.md) — publishing to Maven Central, recovery, and the post-release steps

## Develop

- [Contributing](../CONTRIBUTING.md) — workflow, quality gates, and maintenance tools
- [Architecture](development/architecture.md) — modules, the types that matter, and how they use core
- [Determinism and compatibility](development/determinism-and-compatibility.md) — how a test or an application gets
  its seed, and keeping that and the public API stable
- [Testing and the gate](development/testing.md) — test sets, patterns, the pre-commit gate, and fixes for each
  failing step
- [Dependency reproducibility](development/dependency-reproducibility.md) — build-input policy, the pinned core,
  and verification-metadata updates
- [AGENTS.md](../AGENTS.md) — the repository's rules and reading order in one page

## Maintenance rules

- Public installation examples use `latestGaVersion` from `gradle.properties`, or before the first release the
  version that the development line will release.
- Repository-local consumer examples use `developmentVersion`.
- Internal Markdown links and documentation facts are checked by the pre-commit gate and CI.
