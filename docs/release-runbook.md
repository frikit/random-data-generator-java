# Release Runbook

End-to-end process for publishing `random-data-generator-junit`, `random-data-generator-jackson` and
`random-data-generator-spring-boot-starter` to Maven Central via the Central Portal (<https://central.sonatype.com>).
The three modules are released together, with one version.

## One-time setup

### 1. Central Portal namespace

`io.github.frikit` must be claimed in the Central Portal under the publisher's account. Verify at
<https://central.sonatype.com> → "Namespaces".

### 2. GitHub repository secrets

The release workflow (`.github/workflows/release-maven-central.yml`) needs four repository secrets:

| Secret | Source | Notes |
| --- | --- | --- |
| `CENTRAL_PORTAL_USERNAME` | Central Portal → Account → "Generate User Token" — the **username** field of the resulting token | Short alphanumeric, looks like `VfPXaR` |
| `CENTRAL_PORTAL_PASSWORD` | Same token's **password** field | Long alphanumeric |
| `GPG_SIGNING_KEY` | ASCII-armored GPG private key (`gpg --armor --export-secret-key <key-id>`) | Multi-line; paste verbatim |
| `GPG_SIGNING_PASSWORD` | Passphrase for the GPG key above | |

The GPG public key must be uploaded to a public keyserver (for example `hkps://keys.openpgp.org`) before Sonatype
validation will pass.

## Cutting a release

1. **Decide the version,** as [VERSIONING.md](../VERSIONING.md) defines it. The first release is `0.1.0`. Before
   1.0.0, a minor release, such as `0.2.0`, for removed or incompatibly changed public API or changed seeded output,
   and a patch release, such as `0.1.1`, for fixes only. From 1.0.0, SemVer: a major release for removed or
   incompatibly changed public API, a minor release for compatible additions, and a patch release for fixes only;
   for example `1.1.0`. Confirm the `[Unreleased]` section in `CHANGELOG.md` is final. Every release needs a passing
   `./gradlew checkApiCompatibility`; see [Public API compatibility](#public-api-compatibility).
2. **Build on a released core.** The modules must depend on a random-data-generator-core release from Maven Central,
   never on a development build, and `scripts/verify_release_facts.sh` fails the release otherwise. If
   `coreVersion` in `gradle.properties` still contains `-dev.`, land one pull request on `main` first that:
   - sets `coreVersion` to a core release (from 1.0.0, of the major line that [VERSIONING.md](../VERSIONING.md)
     names), built from the pinned `coreRevision` or a later commit of core's `main`;
   - sets the same version as the default core version of `examples/java-gradle-integrations/build.gradle.kts` and
     `examples/java-maven-integrations/pom.xml`;
   - removes the `<trust>` entry for `random-data-generator-core` from `gradle/verification-metadata.xml`, with its
     `<trusted-artifacts>` element, and records the checksums of the released core: run
     `./scripts/update_verification_metadata.sh` under JDK 21 and JDK 25, each with an empty `GRADLE_USER_HOME`, as
     [dependency reproducibility](development/dependency-reproducibility.md) describes, check that it added only
     the core `<version>` jar, POM and module file and the core dependencies they bring, and confirm the core jar
     with `gh attestation verify --repo frikit/random-data-generator-core <jar>`;
   - removes `coreRevision` from `gradle.properties`, which no script reads once `coreVersion` is a release;
   - names the core version in the changelog, and passes the full gate.
3. **Land any last commits on `main`.** Run `./scripts/pre_commit_check.sh` and `./scripts/verify_examples_local.sh`
   locally; both must pass, and the pre-commit report must show every module at or above its coverage floor.
4. **Cut the release documentation.** Promote `[Unreleased]` to `[<version>] - <YYYY-MM-DD>`, add a fresh empty
   `[Unreleased]` heading, update the diff link at the bottom (for the first release the link names the tag,
   `…/releases/tag/v<version>`), set `latestGaVersion=<version>`, and update the status lines and coordinates in
   `README.md` and `VERSIONING.md`. Run `./scripts/verify_documentation_facts.sh` and commit this release-ready
   documentation before triggering the workflow.
5. **Trigger the workflow.** GitHub UI → "Actions" → "release-maven-central" → "Run workflow":
   - `version`: the SemVer version, no `v` prefix.
   - `publishingType`: `USER_MANAGED` for the first release (gives you a manual gate in the Central Portal UI).
     Switch to `AUTOMATIC` once you trust the pipeline.
6. **Watch the workflow.**
   - "Verify release facts" — the version, the changelog, the released core and the absence of the core trust entry.
   - "Build, test, and check" — clean build, all tests, the coverage floors and the public API check; then validated
     per-module CycloneDX 1.6 SBOMs.
   - "Assemble signed Maven Central bundle" and "Attest release build provenance" — the exact upload ZIP, with signed
     provenance for it, the module jars and the SBOMs.
   - "Keep attested release assets" — keeps those files as the Actions artifact `release-assets-<version>` for 90
     days, so that a resumed run attaches them instead of rebuilding them.
   - "Publish to Maven Central (Central Portal)" — `./gradlew publishAggregationToCentralPortal` uploads the attested
     signed bundle.
   - With `AUTOMATIC`, "Create GitHub Release" tags `v<version>` and attaches the jars, the bundle and the SBOMs in
     the same run. With `USER_MANAGED`, the run stops after the Central upload, without a tag or GitHub release;
     record the release commit it prints.
7. **(USER_MANAGED only) Release in the portal and finish GitHub publication.** <https://central.sonatype.com> →
   "Deployments" → find the upload → "Publish". Validation runs first; if it fails, fix and re-upload. Once Maven
   Central shows the version as published, rerun the workflow before `main` moves and within 90 days of the initial
   run, with the same version, `resumeGithubRelease=true`, and `releaseCommit=<SHA printed by the initial run>`. The
   workflow verifies the commit and the public Central POM of `random-data-generator-jackson`, skips the build and the
   Central upload, checks the release assets that the initial run kept as
   [Release rehearsal and recovery](#release-rehearsal-and-recovery) describes, and creates the tag and GitHub
   release with them. Releases are immutable once published.

## Public API compatibility

[VERSIONING.md](../VERSIONING.md) defines the public API. A minor or patch release keeps all of it from 1.0.0, and
before 1.0.0 a patch release does. `./gradlew checkApiCompatibility --continue` compares every published jar with
the release that `apiBaselineVersion` in `gradle.properties` names. `check`, the pre-commit gate, the CI job
**Public API Compatibility**, the release rehearsal, and the release workflow run it. Before the first release the
property is empty, and the check only reports that there is nothing to compare. During a major line, or a `0.N` line
before 1.0.0, each module's reviewed list of the intended breaks of the line's first release is subtracted; see
[Accepted breaks](#accepted-breaks).

japicmp compares each jar with the released jar from Maven Central and fails on any binary- or source-incompatible
change to public or protected API in the module's package: `io.github.frikit.rdg.junit`, `io.github.frikit.rdg.jackson`
or `io.github.frikit.rdg.spring`. Each module keeps its JPMS name, and its package stays exported if the module ever
gains a descriptor. The `rdg.*` properties bind through the setters of `RdgProperties`, so a removed or retyped
property fails too. The full reports are in `build/reports/api-compatibility/<module>/`.

`./scripts/verify_api_compatibility_check.sh` exercises the check without a release. It publishes every module to a
Maven repository in a temporary directory as version `0.0.0-api-check`, never to `~/.m2`, through a Gradle init script
that it writes there and passes to its own invocations only; the build's repositories stay as they are. It runs the
check against that baseline unchanged, which must pass with no additions in every module, and after adding a public
class to the junit baseline jar and giving it another `Automatic-Module-Name`, which must fail and name both. Against
that baseline it then writes `junit/api/accepted-breaks-0.2.txt` or `junit/api/accepted-breaks-2.0.txt` for one run
each, with `developmentVersion` set on the command line, and deletes them afterwards: on a `0.2.0-SNAPSHOT` and a
`2.0.0-SNAPSHOT` line the check passes only when the file of the line lists every break, and fails on an unlisted and
on a stale entry; on `0.2.1-SNAPSHOT`, `2.1.0-SNAPSHOT`, `0.0.0-SNAPSHOT` and `0.3.0-SNAPSHOT` the file
`junit/api/accepted-breaks-0.2.txt` itself fails it. The script pins the messages the check prints, so a change to
them changes the script too. The full pre-commit gate runs it, so the check is known to work before the first release
sets `apiBaselineVersion`. The script skips itself while an accepted-breaks file has entries, because a build compared
with itself makes none of them.

A failure names each broken declaration on its own line:

```text
random-data-generator-spring-boot-starter breaks the 0.1.0 public API (1 incompatible change):
  io.github.frikit.rdg.spring.RdgProperties#setSeed(java.lang.Long): METHOD_REMOVED (breaks binary and source)
```

During a major or `0.N` line, the failure also names the module's accepted-breaks file. What to do:

- **An addition** passes; list it under Added in the changelog. A method added to an interface or abstract class
  that users implement, such as `RdgProviderCustomizer`, needs a default implementation, or the check reports it.
- **A deprecation** is how a minor release retires API from 1.0.0: keep the declaration, mark it `@Deprecated` with a
  `@deprecated` tag that names the replacement, and list it under Deprecated in the changelog. The check passes.
- **A removal or an incompatible change** fails; restore the baseline declaration. Only a major release, or before
  1.0.0 a minor release such as `0.2.0`, removes or changes public API: while the development line is that release's,
  a break that its plan names is listed as [Accepted breaks](#accepted-breaks) describes, and the baseline stays at
  the last release of the previous line until the release ships.
- japicmp rejects an element added to a Java annotation, such as `@RdgSeed`, even when it has a default value; give
  the new setting another form, such as a new annotation.

The check does not cover:

- Nullness, such as a `@Nullable` added to a return type. japicmp does not see a type-use annotation; review such
  changes by hand.
- Names that are not declarations: the `rdg.junit.*` settings and their `RDG_JUNIT_*` variables, the report entry
  keys, the bean names, the configuration metadata and the layout of the printed replay commands.
- Behaviour: seeded output and replay stay with the tests, such as `RdgExtensionFactoryPinEngineTest` and
  `RdgExtensionReplayEngineTest`.

After each release the baseline moves to it; see [Post-release](#post-release).

### Accepted breaks

A major release, or before 1.0.0 a minor release that opens a `0.N` line, is the only one that may break the public
API, and only where its plan says so. Each module may have an accepted-breaks file named after the development line:

- while `developmentVersion` is a major `N.0.0-SNAPSHOT`, `<module>/api/accepted-breaks-N.0.txt`, such as
  `junit/api/accepted-breaks-2.0.txt`;
- while it is a `0.N.0-SNAPSHOT` before 1.0.0, `<module>/api/accepted-breaks-0.N.txt`, such as
  `junit/api/accepted-breaks-0.2.txt`.

The baseline stays at the last release of the previous line, and the check subtracts the breaks that the file lists:

- Each line names one break exactly as the check prints it; leading and trailing spaces are ignored, so the lines of
  a failure can be pasted as they are. Blank lines and lines that start with `#` are ignored; put the reason above
  each entry, since entries contain `#`.
- The check fails on an unlisted break, on an entry that no break matches any more, and on an entry listed twice,
  so the file always lists exactly the module's breaks, the JPMS module-name and package-export lines included.
- It fails on any `accepted-breaks-*.txt` while `developmentVersion` is neither a major `N.0.0-SNAPSHOT` nor a
  `0.N.0-SNAPSHOT`, and on one for another line, so no patch release, and from 1.0.0 no minor release, ships a break.
  The release build of that line (`-PreleaseVersion=N.0.0` or `-PreleaseVersion=0.N.0`) still accepts the listed
  breaks, because the line is read from `developmentVersion`.

To add an entry, make the break in the pull request that implements the plan item, run
`./gradlew checkApiCompatibility --continue`, paste each line it lists into the module's file under a comment that
gives the reason, list the change in the changelog under Removed or Changed, and run the check again. Review approves
each entry as one that the plan names. Reverting a break means deleting its entry too.

When that release ships, its close-out moves the baseline to it and deletes every accepted-breaks file; see
[Post-release](#post-release).

## Release rehearsal and recovery

Before dispatching a release, rehearse the exact non-publishing quality and artifact checks from a clean version
decision:

```bash
JAVA_HOME=<JDK 21+> ./scripts/verify_release_rehearsal.sh <version>
```

The rehearsal validates SemVer, requires that `v<version>` does not already exist locally, verifies the runbook
recovery markers, and runs the release-facts, documentation-facts, build, and release-SBOM checks with
`-PreleaseVersion=<version>`. The release-facts check fails while the build still uses a core development build. It
never reads publication credentials, tags a commit, uploads artifacts, or contacts Maven Central.

If a release workflow fails, first identify the last completed step and check Central Portal before retrying:

| Last completed step | Safe recovery |
| --- | --- |
| Before **Publish to Maven Central** | Fix the failure and dispatch the normal workflow again. No immutable artifact has been uploaded. |
| **Publish to Maven Central** completed, but the deployment is pending | Do not re-upload. Complete validation and publish in Central Portal; then rerun before `main` moves, and within 90 days of the initial run, with `resumeGithubRelease=true` and the recorded `releaseCommit`. |
| **Publish to Maven Central** completed, but **Create GitHub Release** failed | Verify the exact version and target commit in Central Portal, then re-dispatch within 90 days of the initial run with the same version, `resumeGithubRelease=true`, and the recorded `releaseCommit`. An existing tag is accepted only when it already points to that commit. |
| `main` moved after a USER_MANAGED upload | Do not tag the newer commit or re-upload immutable coordinates. Repair the GitHub release at the recorded release commit by hand, as [Manual GitHub release repair](#manual-github-release-repair) describes. |
| A resumed run failed in **Find**, **Download**, or **Verify the original release assets** | Do not rebuild or re-sign. Follow [Manual GitHub release repair](#manual-github-release-repair). |
| Maven Central has already published the version | Never rerun the Central upload. Published coordinates are immutable. Repair only the missing GitHub release/announcement and retain the original version. |

`resumeGithubRelease=true` is a recovery control, not a shortcut: it must only be used after confirming that the
Central deployment for that exact version and commit exists. The workflow requires the recorded commit, verifies the
public Maven Central POM, and refuses an existing tag unless it resolves to that same commit. It does not build,
sign, or attest again. It takes the `release-assets-<version>` artifact that a run of the workflow at the recorded
commit kept, and when several runs kept one, the artifact of the one run that succeeded. It attaches those files
only when each passes `gh attestation verify` as built by the workflow from the recorded commit on `main`, when they
are exactly the files that this run attested, and when every jar, and every file and signature in the signed bundle
other than its checksums, is the file that Maven Central serves. Maven Central holds no SBOMs; the run's attestation
binds them to the bundle. GitHub keeps the artifact for 90 days.

### Manual GitHub release repair

A resumed run that cannot attach the initial run's release assets fails and points here. Never rebuild them instead:
a new build signs and describes other files than the ones Maven Central holds.

- **Several runs kept assets.** The failed step lists them. Delete the `release-assets-<version>` artifacts of the
  runs whose bundle Maven Central does not hold, then resume again.
- **The kept assets fail a check, or `main` moved.** A network failure needs only another resumed run. Otherwise
  download the artifact of the run that uploaded to Maven Central with
  `gh run download <run-id> --repo frikit/random-data-generator-java --name release-assets-<version>`, verify each
  file with
  `gh attestation verify --repo frikit/random-data-generator-java --signer-workflow frikit/random-data-generator-java/.github/workflows/release-maven-central.yml --source-digest <releaseCommit> <file>`,
  and create the tag and GitHub release at the recorded commit with those files.
- **No kept assets remain**, for example because the artifact expired. Create the tag and GitHub release at the
  recorded commit with the module jars that Maven Central serves, after `gh attestation verify` passes for each, and
  say in the release notes that the signed bundle and the SBOMs are not attached.
- In either case the release notes name the core version, as the workflow's do: "Built and tested with
  io.github.frikit:random-data-generator-core:<coreVersion>.", with `coreVersion` read at the recorded commit.

## Post-release

- Verify each module on Maven Central, such as
  `https://repo1.maven.org/maven2/io/github/frikit/random-data-generator-junit/<version>/` (allow up to ~30 minutes
  for index propagation).
- Download each `random-data-generator-<module>.cdx.json` release asset and confirm its metadata component version
  matches the release tag.
- Verify a downloaded jar, SBOM, or `aggregation.zip` with
  `gh attestation verify --repo frikit/random-data-generator-java <path>`.
- Run the Central-only consumer gate after the coordinates are visible:
  `RDG_VERSION=<version> ./scripts/verify_examples_central.sh`. It runs the Maven and Gradle integration consumers
  without Maven-local resolution, with the core release that `coreVersion` names (`RDG_CORE_VERSION` overrides it).
- Land a follow-up version-facts commit on `main`: set `developmentVersion` to the next `*-SNAPSHOT`, retain
  `latestGaVersion` at the release just published, and move the public API baseline to it. Set
  `apiBaselineVersion=<version>`, which the check resolves from Maven Central. The new baseline jars need checksums
  before strict verification accepts them: run `./scripts/update_verification_metadata.sh` under JDK 21 and JDK 25,
  as [dependency reproducibility](development/dependency-reproducibility.md) describes, check that it added only the
  `random-data-generator-*` `<version>` jars and module files, and confirm each jar with
  `gh attestation verify --repo frikit/random-data-generator-java <jar>`. Then run
  `./scripts/verify_documentation_facts.sh` and `./gradlew checkApiCompatibility`; the published install guidance
  stays unchanged.
- After a major release `N.0.0`, or a `0.N.0` before 1.0.0, the same commit deletes every
  `<module>/api/accepted-breaks-N.0.txt` or `<module>/api/accepted-breaks-0.N.txt`: against the new baseline each
  entry would be stale, and on the next development line the check rejects the files. When a commit opens such a line
  by setting `developmentVersion` to `N.0.0-SNAPSHOT` or `0.N.0-SNAPSHOT`, it may add an empty accepted-breaks file
  of that line with a header comment to each module.
- The user guides of these modules are in random-data-generator-core's documentation site. If the coordinates they
  show are not the new version, update them with a pull request to core before announcing the release broadly.

## Troubleshooting

- **"Invalid credentials" on upload** — regenerate the user token in Central Portal; it shows only once.
- **"Signature validation failed"** — confirm the GPG public key is on a public keyserver and the private key in
  `GPG_SIGNING_KEY` matches.
- **"namespace not claimed"** — finish namespace verification at <https://central.sonatype.com> → "Namespaces"
  before retrying.
- **POM validation errors** — Central Portal requires `name`, `description`, `url`, `licenses`, `developers`, and
  `scm`; all are wired in `buildSrc/src/main/kotlin/rdg-publishing-conventions.gradle.kts`. Each module also has a
  distinct `<description>`.
- **"coreVersion is <version>; a release needs a random-data-generator-core release from Maven Central"** — step 2
  is not done; the workflow never builds core itself.
