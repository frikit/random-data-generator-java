## Summary

<!-- 1–3 sentences. What does this PR change and why? Lead with the why. -->

## Changes

<!--
Bulleted list of the meaningful changes. Group by module if relevant
(jackson / junit / spring-boot-starter / docs / build).
-->

-

## Test plan

<!-- How did you verify the change? New tests, manual run, etc. -->

-

## Pre-submit checklist

- [ ] `./scripts/pre_commit_check.sh` passes locally (formatting, compile,
      tests, Javadoc, and each module's coverage floor).
- [ ] Public-API changes are reflected in `README.md`, the Javadoc, and
      `CHANGELOG.md` `[Unreleased]`.
- [ ] Public-API changes follow [VERSIONING.md](../VERSIONING.md): nothing is removed or changed
      incompatibly outside a major release (before 1.0.0, a minor release such as 0.2.0), deprecations
      name their replacement, and existing seeded output changes only to restore a documented contract
      or in such a release.
- [ ] No committed credentials, tokens, or `org.gradle.java.home` overrides.

## Related

<!-- Linked issues, PRs, migration docs, or current roadmap items. For example: closes #123. -->
