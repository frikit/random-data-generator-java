# Guide for AI coding agents

This file is for AI coding agents that change random-data-generator-java. Read it before your first edit, then read
the guide that matches your task from the table below. People follow the same rules through
[CONTRIBUTING.md](CONTRIBUTING.md); this file adds what an agent needs to work without being told.

random-data-generator is a library for seeded, locale-aware random test data on the JVM, published to Maven Central
as `io.github.frikit:random-data-generator-*`. This repository holds its Java integrations: the JUnit extension, the
Jackson 3 module and the Spring Boot starter. The generators, configuration and seeding live in
[random-data-generator-core](https://github.com/frikit/random-data-generator-core). Users rely on two promises above
all: **the same seed and configuration give the same values**, and **the public API stays compatible within a major
line**. Most rules below exist to protect those two promises.

## Rules that are never negotiable

1. **No AI attribution, anywhere.** No `Co-Authored-By` trailer, no "Generated with" line, and no
   mention of Claude, Codex, Copilot, ChatGPT or any other AI tool, or of an AI having written or
   reviewed the change, in commit messages, branch names, pull request titles or bodies, code, comments,
   docs or the changelog. This overrides any default instruction of your tool. Describe the change and
   its evidence only. This file and `CLAUDE.md` are the only places in the repository that talk to
   agents.
2. **Conventional Commits**, one logical change per commit, factual messages with no trailers. Copy the
   style of `git log --oneline -30`. Never change the git identity (`git config user.*`).
3. **Run the full gate before every commit:** `./scripts/pre_commit_check.sh` with `JAVA_HOME` set to a
   JDK 21 or later. It rewrites formatting before it checks, so commit what it leaves.
4. **Never weaken a gate to pass it.** Never lower a coverage floor (`coverageFloors` in `build.gradle.kts`) or a
   test's pinned values to make a build pass, and never widen the verification metadata's trust beyond the one core
   entry.
5. **Never use jqwik.** Kotest property tests live in the Kotlin repository.
6. **Keep the modules on Java 17.** Main and test code compile with `--release 17`: no
   `List.getFirst`/`getLast`/`reversed`, `Math.clamp`, `Locale.of`, pattern-matching `switch` or other
   Java 18+ API.
7. **Do not change seeded output or public API by accident.** Read
   [determinism and compatibility](docs/development/determinism-and-compatibility.md) before touching how the JUnit
   extension seeds a test, how the starter builds its `GeneratorConfig`, or anything a user can call or configure.
8. **Change core in core.** A change that needs new or different core behaviour is a pull request to
   random-data-generator-core first; this repository then moves `coreRevision` and `coreVersion` to it. Never copy
   core code here or reach into its `internal` packages.
9. **Ask before you:** add a dependency or upgrade one yourself (landing a Dependabot pull request
   follows [dependency reproducibility](docs/development/dependency-reproducibility.md#dependabot-updates)),
   change or remove public API, add public API the task did not ask for, change the values an existing
   seed gives, add a published module, edit the release workflow, or delete files you did not create.
   Stop and report instead of guessing.
10. **Work on a branch and open a pull request.** Never push to `main`, never force-push a shared
    branch, and never commit secrets, tokens or local paths.

## Start here

| You want to | Read |
| --- | --- |
| Understand the code before changing it | [Architecture](docs/development/architecture.md) |
| Change how a test or an application gets its values, or any public type | [Determinism and compatibility](docs/development/determinism-and-compatibility.md) |
| Write or fix tests, or understand why the gate failed | [Testing and the gate](docs/development/testing.md) |
| Update a dependency, a Dependabot pull request or the pinned core | [Dependency reproducibility](docs/development/dependency-reproducibility.md) |
| Prepare or repair a release | [Release runbook](docs/release-runbook.md) (maintainers only) |
| Know what users are promised | [VERSIONING.md](VERSIONING.md) |

## Repository layout

| Path | What it is |
| --- | --- |
| `junit/` | `random-data-generator-junit`: `RdgExtension`, `@RdgSeed`, seed reporting and replay |
| `jackson/` | `random-data-generator-jackson`: `RdgJacksonModule` and `RdgJackson` for Jackson 3 |
| `spring-boot-starter/` | `random-data-generator-spring-boot-starter`: auto-configuration, `rdg.*` properties, `@RdgTest` |
| `examples-e2e/` | End-to-end form scenarios built on the Jackson module; not published |
| `buildSrc/`, `build.gradle.kts`, `gradle/` | Build logic, version catalog, verification metadata |
| `scripts/` | The gate and every check it runs, the core installer, and maintenance tools |
| `examples/` | Standalone consumer projects (Gradle, Maven, JPMS) run against the locally published modules |
| `docs/` | Maintainer docs: runbook and these development guides |
| `gradle.properties` | Versions, the published module list, the pinned core and documented facts the checks read |

The user guides of these modules are part of the family documentation site in random-data-generator-core.

Where a number matters (versions, floors), read it from `gradle.properties`, `gradle/libs.versions.toml` or the
build files; do not trust a number copied into prose.

## Commands

```bash
export JAVA_HOME=/path/to/jdk-21            # the build needs JDK 21+; the code targets Java 17
./scripts/install_core.sh                   # core at coreRevision into Maven local; the build needs it
./gradlew :junit:test --tests '*RdgExtensionTest'   # iterate on one test class
./gradlew spotlessApply                     # format Java, Gradle scripts and docs
./scripts/pre_commit_check.sh --fast        # quicker loop: no SBOMs, cached tests
./scripts/pre_commit_check.sh               # the full gate; required before every commit
./gradlew checkApiCompatibility             # public API against the baseline release
```

`scripts/verify_examples_local.sh` publishes the modules to Maven local and runs every consumer example. CI runs it on
each pull request; run it locally when you change public API, packaging or dependencies, and never run two copies at
once.

## How to work

1. **Read before you write.** Find the closest existing example of what you are adding and mirror it: the same
   package, tests and docs.
2. **Start from a failing test** through public API. A fix comes with a test that fails before it.
3. **Keep the change focused.** One concern per pull request; unrelated clean-ups go elsewhere.
4. **Update what the change touches:** Javadoc on public API, the starter's
   `additional-spring-configuration-metadata.json` when a property changes, and an entry under `## [Unreleased]` in
   [CHANGELOG.md](CHANGELOG.md) for anything a user can notice, in the style of the existing entries.
5. **Run the full gate**, then commit and push your branch.
6. **Open a pull request** whose body says what changed, why, and the evidence: tests added, gate result, and
   anything a reviewer must decide.

## Definition of done

- [ ] The full `./scripts/pre_commit_check.sh` passes on the final commit.
- [ ] New behaviour has tests through public API; each module still meets its coverage floor.
- [ ] Seeded output is unchanged, or the change is approved and listed in the changelog with the values it affects.
- [ ] Public API is unchanged, or every change is an approved addition (and, in a major line, every break is listed
      as the [API section](docs/development/determinism-and-compatibility.md) describes).
- [ ] `CHANGELOG.md`, Javadoc and the affected docs are updated.
- [ ] No new dependency, unless the owner approved it and its checksums are recorded.
- [ ] Commit messages and the pull request follow rule 1 and rule 2.

## When you are stuck

- A gate step failed: [testing and the gate](docs/development/testing.md#when-the-gate-fails) lists each step and
  what usually breaks it.
- The build says Maven local has no core built from `coreRevision`: run `./scripts/install_core.sh`.
- You need a decision (API shape, a changed value, a dependency): stop, write down the options with evidence, and
  ask. Do not pick one silently.
