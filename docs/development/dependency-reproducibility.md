# Dependency reproducibility

The build pins direct dependency versions and rejects non-reproducible selectors. Gradle wrapper distributions are
checksum-verified and GitHub Actions are SHA-pinned. `gradle/verification-metadata.xml` holds reviewed SHA-256
checksums for every resolved external artifact, random-data-generator-core included. The one exception is allowed
only while the build uses a development build of core, which is built locally from a pinned commit; see
[development builds of core](#development-builds-of-core).

## Repository policy

Dependencies come from Maven Central, random-data-generator-core included. Only while `coreVersion` in
`gradle.properties` is a development version (it contains `-dev.`) does `settings.gradle.kts` take `io.github.frikit:random-data-generator-core`, and only that module,
from Maven local (`exclusiveContent`). `RepositoriesMode.FAIL_ON_PROJECT_REPOS` stops a project or plugin from adding
another repository. Plugins come from the Gradle Plugin Portal and Maven Central, and `buildSrc` declares Maven
Central explicitly.

`scripts/verify_api_compatibility_check.sh` alone adds a repository, for its own invocations: a Gradle init script in
a temporary directory makes a Maven repository there the only source of the published modules at version
`0.0.0-api-check`, the baseline it has just published. It runs the check with `--dependency-verification lenient`,
because that baseline has no reviewed checksum, and fails if any other artifact of the invocation lacks one.

Every configuration calls Gradle's `failOnNonReproducibleResolution()`, so dynamic selectors such as `1.+`, version
ranges and changing modules fail. A core development version is a fixed version named after its commit, not a
snapshot.

The standalone builds under `examples/` resolve from Maven local and then Maven Central: they are consumer
simulations of the modules published to Maven local, with no verification metadata.

## Moving the pinned core

`coreVersion` names the random-data-generator-core release that the modules build against. The build takes it from
Maven Central like any other dependency, and `scripts/install_core.sh` does nothing. To move it to another release,
in one pull request:

1. Set `coreVersion` to the release; from 1.0.0, a release of the major line that [VERSIONING.md](../../VERSIONING.md)
   names.
2. Set the same core version as the default of `rdgCoreVersion` in
   `examples/java-gradle-integrations/build.gradle.kts` and of `rdg.core.version` in
   `examples/java-maven-integrations/pom.xml`; `verify_documentation_facts.sh` checks both.
3. Record the checksums of the new core jar, POM and module file, and of any dependency it adds or updates, as
   [below](#updating-verification-metadata) describes, and confirm the core jar with
   `gh attestation verify --repo frikit/random-data-generator-core <jar>`.
4. Run the full gate and read each failure as [testing](testing.md#tests-and-the-pinned-core) describes.
5. Add a `CHANGELOG.md` entry when users can notice the new core.

### Development builds of core

A change that needs core behaviour that no release has yet can build against a merged commit of core until that
release is out. `coreRevision` in `gradle.properties` is then the full SHA of a commit on core's `main`, and
`coreVersion` is `<X.Y.Z>-dev.` followed by its first 12 characters, where `X.Y.Z` is the next release of core: core's
development line without `-SNAPSHOT`, for example `0.2.0-dev.<sha12>`. `scripts/install_core.sh` builds that commit with
core's own build and verification metadata, from the sibling checkout `../random-data-generator-core` (or
`RDG_CORE_DIR`) when it has the commit and from GitHub otherwise, and installs it to Maven local with a marker that
holds the commit and the jar's SHA-256. `settings.gradle.kts` refuses any other core jar. Such a jar has no fixed
checksum, so the verification metadata needs one `<trust>` entry, in `<trusted-artifacts>`, that matches every
`random-data-generator-core` development version; its dependencies are verified as usual.

To pin one, in one pull request:

1. Land the core change on core's `main` on GitHub first. With a sibling checkout the script checks the sibling's own
   `main`, but CI clones GitHub, so an unpushed commit passes locally and fails in CI.
2. Set `coreRevision` and `coreVersion` together; the gate, the script and the build refuse a pair that does not
   match.
3. Set the same core version as the example defaults above.
4. Add the trust entry, run `./scripts/install_core.sh`, and record the checksums of any runtime dependency that the
   new core adds or updates, as below.
5. Run the full gate and add a `CHANGELOG.md` entry when users can notice the new core.

A release of this repository needs a core release: `scripts/verify_release_facts.sh` fails while `coreVersion` is a
development version or the verification metadata trusts core builds. Step 2 of the
[release runbook](../release-runbook.md) moves `coreVersion` back to a release, removes the trust entry and
`coreRevision`, and records the checksums of the released core.

## Updating verification metadata

When a reviewed dependency update adds artifacts, regenerate the SHA-256 metadata:

```bash
JAVA_HOME=<JDK 21+> ./scripts/update_verification_metadata.sh
```

The script installs a core development build if `coreVersion` names one, then runs each task graph that CI, the release workflow and the gate use with
`--write-verification-metadata sha256`, because Gradle records only what an invocation resolves:

| Invocation | Graph |
| --- | --- |
| `spotlessCheck build` | compilation, all tests, coverage, Javadoc, and the public API check (japicmp and the `apiBaselineVersion` jars) |
| `verifyReleaseSboms` | CycloneDX, in its own invocation as in CI |
| `nmcpZipAggregation` | publications for Maven Central and Maven local |

On an unchanged dependency set the script is a no-op. It fails if an existing artifact gains a second checksum
(`<also-trust>`) or a new trust exception appears: different bytes need investigation, not acceptance. Review the XML
diff and require all of the following before committing it:

1. Every component is explained by the current build and the intended update.
2. Every new artifact has a SHA-256 checksum, and there is no trusted-artifact exception other than the core entry
   that a development build of core needs.
3. Direct dependency and plugin versions match their official release pages or Maven Central metadata.
4. `./scripts/pre_commit_check.sh` passes in strict mode.

Gradle keeps entries that are no longer used. To prune them, move the file out of the repository and run the script
under a JDK 21 and a JDK 25, each with an empty `GRADLE_USER_HOME`. It bootstraps a new file, which has the core trust
entry only while `coreVersion` names a development build; confirm with `git diff` that it only removes components.

### Dependabot updates

Dependabot cannot run the script, so its Gradle pull requests fail verification whenever they add artifacts. Minor
and patch updates of the main build arrive as one grouped pull request each week; major updates arrive separately.
For each one:

1. Run `./scripts/fix_dependabot_pr.sh <pull-request-number>` (it needs `gh` and `jq`) with `GRADLE_USER_HOME` set to
   a new, empty directory, because a warm cache can skip parent POMs that CI then rejects. It checks the branch out
   into a temporary worktree, runs `update_verification_metadata.sh` under every JDK in `RDG_METADATA_JDKS` (a JDK 21
   and a JDK 25 directory, colon-separated: CI's cold Java 25 job resolves entries that a Java 21 run can miss),
   commits the metadata, and prints the added components. The worktree has no sibling core checkout, so a core
   development build comes from Maven local or GitHub unless `RDG_CORE_DIR` names one.
2. Review the diff with the checklist above. Check a new Gradle wrapper against the checksums Gradle publishes, and a
   new GitHub Action commit against its release tag.
3. Run `./scripts/pre_commit_check.sh` in the kept worktree, and add a `CHANGELOG.md` entry when the updated library
   reaches users through a published module's POM.
4. Push with the command the script prints, or pass `--push`. Dependabot stops rebasing a branch that carries manual
   commits; comment `@dependabot rebase` if the base moves.

Several Dependabot pull requests can land together: merge their branches into one new branch from `main`, run the
script there under a JDK 21 and a JDK 25 with an empty `GRADLE_USER_HOME` each, follow steps 2 and 3, and merge with
a merge commit, so each Dependabot pull request closes as merged. The examples under `examples/` get separate Gradle
and Maven pull requests, which ignore `io.github.frikit` modules and need no metadata. Core moves by hand, as
[moving the pinned core](#moving-the-pinned-core) describes.

Checksums give integrity once this baseline is reviewed; they do not prove publisher identity.

## Dependency locking

Dependency locking is not enabled: direct versions are exact and non-reproducible selectors fail, but the resolved
transitive graph has no committed lock state. Re-evaluate locking if the same source selects different transitive
versions or a dependency needs a version range.
