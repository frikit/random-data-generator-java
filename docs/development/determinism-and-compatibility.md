# Determinism and compatibility

These modules make two promises that a change can break without a single test failing in the place you edited:
**the same seed and configuration give the same values**, and **public API stays compatible**. The values
themselves come from random-data-generator-core; what these modules own is the configuration they hand to core.
This guide says what each promise covers here, how changes break it by accident, and what to do when a change is
meant to alter it. The user-facing policy is [VERSIONING.md](../../VERSIONING.md); this guide is how to keep it.

## What is promised

- **Seeded output.** With the same core, the same `@RdgSeed`, replay setting or set of `rdg.*` properties gives the
  same `GeneratorConfig`, and so the same values. A minor or patch release of these modules keeps that, so a seeded
  test changes values only when it moves to a core release that changes them. Before 1.0.0 only a patch release
  keeps them; a minor release such as 0.2.0 may change them. Core's own promise is in its
  [determinism guide](https://github.com/frikit/random-data-generator-core/blob/main/docs/development/determinism-and-compatibility.md).
- **Replay.** A replay command that the JUnit extension printed replays with every later release of its major line
  (from 1.0.0; before it, of its `0.N` line).
  The recipe format belongs to core; these modules accept it as `base64:` followed by URL-safe Base64 without
  padding, or as literal text with `\n` line separators, in `rdg.recipe`, `rdg.junit.recipe` and
  `rdg.junit.class-recipe`.
- **Public API.** The public types and members of `io.github.frikit.rdg.junit`, `io.github.frikit.rdg.jackson` and
  `io.github.frikit.rdg.spring`, the JPMS names of the three jars, the `rdg.*` properties and bean names, the
  `rdg.junit.*` settings and their `RDG_JUNIT_*` variables, and the report entries `rdg.seed` and `rdg.recipe`. A
  minor or patch release only adds; removals and incompatible changes wait for a major release, after a deprecation
  in a minor release that names the replacement. Before 1.0.0 a patch release keeps the API, and a minor release such
  as 0.2.0 may remove or change it, each change listed in the changelog.

## How the JUnit extension seeds a test

`RdgExtension` builds one `GeneratorConfig` per scope (a test, or a test class for its class-level methods), in
this order of precedence:

1. For a class scope only, the class's entry in `rdg.junit.class-recipe`.
2. `rdg.junit.recipe`, parsed by core's `GenerationRecipe`, or `rdg.junit.seed`, a numeric seed. Setting both is a
   configuration error, so the replay commands of a run whose environment has `RDG_JUNIT_SEED` start with
   `env -u RDG_JUNIT_SEED`, and a run that took it from `rdg.junit.seed` names that setting as the one to remove.
3. The nearest `@RdgSeed`: on the method, then the class, then the enclosing classes of a `@Nested` test. A
   `value` becomes `GeneratorConfig.builder().seed(long)`, and a `text` becomes `seed(String)`, core's string seed.
4. Otherwise a seed drawn from a `java.util.Random` shared by the JVM, which the failure output reports.

With `rdg.junit.snapshot-clock=true` the configuration gets a fixed clock, unless a recipe already fixed it. A
`RandomDataGenerator` parameter is built once per scope with `RandomDataGenerator.of(config)` and shared by every
such parameter of that scope, so its streams continue from the constructor to `@AfterEach`.

## How the starter builds its configuration

`RdgAutoConfiguration` uses `rdg.recipe` alone when it is set, and fails startup when a property that the recipe
records is set next to it. Otherwise it starts from `GeneratorConfig.builder()` and sets only the properties that are
present: the locale is parsed as a BCP 47 tag that may use `_`, `rdg.clock` is a fixed instant in `rdg.clock-zone`
or UTC, and when only one bound of `rdg.*-string-length` or `rdg.*-collection-size` is set, the other comes from
`GeneratorConfig.defaults()`.

## How seeded output changes by accident

Everything above decides values. The usual causes:

- **One more setting.** A builder call that the extension or the starter adds for everyone, such as a locale, a
  clock or a policy, changes the values of every user who did not ask for it.
- **A different seed call.** Deriving a text seed by hand instead of passing it to `seed(String)`, or turning a
  numeric seed into a string, changes every value.
- **A different session.** Building a session per parameter or per method, instead of one per scope, restarts
  streams that users expect to continue.
- **A different scope.** Resolving a parameter against the class instead of the test, or the other way round, gives
  it another configuration.
- **A different precedence** between the replay settings, `@RdgSeed` and the class recipe.
- **Filled defaults.** A starter property that now has a value when unset, or a bound filled from somewhere other
  than `GeneratorConfig.defaults()`.
- **Another core.** Moving `coreRevision`, and later `coreVersion`, brings core's own changes. A value that moves
  then is core's change: check core's changelog, and treat a change it does not list as a finding for core.

## How to check that you changed nothing

1. **Before you edit,** find the tests that pin exact values or compare with core directly.
   `RdgExtensionFactoryPinEngineTest` pins the values that class-level methods, a `@MethodSource` factory and its
   invocations receive for each way of fixing their seeds. `RdgExtensionTest` compares injected configurations and
   sessions with ones built from the same seed through core. `RdgExtensionReplayEngineTest` checks the printed
   replay commands and the precedence of their sources. `RdgAutoConfigurationTest` and `RdgRecipeExclusivityTest`
   cover the starter's configuration, and `JunitReplayExampleTest` in the integration examples replays a printed
   command end to end.
2. **If nothing pins it,** add a pin test first, on the unchanged code: record a few values for two or three seeds
   and assert them exactly. See it pass before you make the change; it then shows that the values held.
3. A pinned value that changes is a finding, not a test to update. Never edit an expected value to make a test pass
   unless the change is approved, as below.

## How to make an intended change

- **A new option** that users turn on explicitly, such as a new `rdg.*` property or `rdg.junit.*` setting, leaves
  everyone else's configuration alone. Pin that the default output is unchanged and test the new one. A starter
  property that the recipe records also goes into `explicitlySetRecipeProperties` and the configuration metadata.
- **A new core setting** reaches users here only when a module exposes it. Expose it where its kind already is,
  with core's default, so that existing configurations stay the same.
- **A change to existing output,** such as a new default, is a change for every user. Only a major release makes it,
  or before 1.0.0 a minor release such as 0.2.0, and the changelog lists the values it affects.

## Public API

`./gradlew checkApiCompatibility` (part of `check` and of the gate) compares each jar, with japicmp, with the release
that `apiBaselineVersion` in `gradle.properties` names. Until the first release that property is empty and the check
only says so; `scripts/verify_api_compatibility_check.sh`, which the full gate runs, then shows that it works, against
a baseline it publishes to a temporary repository. Additions pass; a removed or incompatibly changed declaration fails, one line per declaration. The
report is under `build/reports/api-compatibility/<module>/`. The check also fails when a jar's JPMS name changes or
its package is no longer exported. The `rdg.*` properties bind through the setters of `RdgProperties`, so a removed or
retyped property fails it too. It does not see everything:

- **Names that are not declarations:** the `rdg.junit.*` settings, the `RDG_JUNIT_*` variables, the report entry keys
  as text, the bean names, the configuration metadata and the replay command layout.
- **Annotations.** japicmp rejects an element added to an annotation such as `@RdgSeed` even when it has a default
  value; give the new setting another form.
- **Nullness and type arguments.** Removing `@Nullable` from a parameter, or narrowing a generic bound, can break
  callers without failing the check. Read the report's list of new and modified members and judge them yourself.
- **Behaviour.** A method that keeps its signature but changes what it returns or throws is a change for users even
  though the check passes.

### Removing or changing API

1. In a minor release, deprecate it with `@Deprecated` and Javadoc that names the replacement, and list the
   deprecation in the changelog. Before 1.0.0 the deprecation is optional.
2. Remove it only in a major release, or before 1.0.0 in a minor release. While `developmentVersion` is a major
   `N.0.0-SNAPSHOT`, or a `0.N.0-SNAPSHOT` before 1.0.0, every break that the release plan names goes into
   `<module>/api/accepted-breaks-N.0.txt` or `<module>/api/accepted-breaks-0.N.txt`, exactly as the check prints it,
   in the same pull request. An unlisted break fails, and so does a listed break that no longer occurs. The
   [release runbook](../release-runbook.md#accepted-breaks) describes the files and how they are deleted after the
   release.
3. List the removal under `### Removed` in the changelog, with what users move to.

## Changelog

Every change a user can notice gets an entry under `## [Unreleased]` in `CHANGELOG.md`, in the section that fits
(`Added`, `Changed`, `Deprecated`, `Removed`, `Fixed`, `Security`). Write it for a user, not for a reviewer: what they
can now do or what changed for them, with the API and property names and, for output changes, the values. Read a
few existing entries first and match their style. A move of the pinned core that users can notice gets an entry too.
Changes with no effect on users (tests, build internals) need no entry, except dependency updates that reach users
through the published POMs.
