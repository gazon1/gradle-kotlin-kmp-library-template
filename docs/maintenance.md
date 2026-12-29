# Maintenance contract

This page describes what the template guarantees to the projects that use it, and what a
maintainer has to re-verify after a change. The bootstrap steps for a new repository are in
the [bootstrap guide](bootstrap.md); the verified contracts are listed in the
[support matrix](support-matrix.md).

## Ownership

| Area | Owner | Change rule |
| --- | --- | --- |
| Tool versions in `mise.toml` and `mise.lock` | template | Update with `mise` and keep the lock file in sync. |
| Dependency and plugin versions in `gradle/libs.versions.toml` | template | Update together with the tested toolchain. |
| Gradle version in `gradle/wrapper/gradle-wrapper.properties` | template | Update the wrapper properties and the wrapper JAR. |
| Convention plugins in `build-logic/` | template | Keep the profile contracts intact; see the ADRs. |
| Verification expectations, fixtures, and CI lanes | template | Extend them with the contract they protect. |
| Published coordinates, POM metadata, and samples | consumer | Verified by the policy and baseline checks, but owned by the consumer. |
| Release credentials and repository settings | consumer | Never stored in the repository. |

A consumer may change the sample code, coordinates, and documentation freely. Everything in the
left column keeps the same meaning for as long as the consumer uses the template.

## Changing the supported toolchain

The tested combination is Gradle 9.8.1, Kotlin Gradle Plugin 2.5.0, AGP 9.4.1, JDK 21 to run
Gradle, and a JDK 17 toolchain for compilation and tests. Update the pins together:

1. Update `gradle/libs.versions.toml` and, when required, `gradle/wrapper/gradle-wrapper.properties`.
2. Check the compatibility tables for Kotlin, Gradle, and AGP, and record the ranges in
   [ADR 0001](decisions/0001-library-profiles.md).
3. Run the whole matrix: the JVM profile, the Android + JVM profile, the API baseline, the
   coverage floor, the published-artifact consumer, and the regression suite.
4. Regenerate the API dumps and review the diff when a public signature changed.
5. Update the expected model in `build-logic/src/main/kotlin/verification-convention.gradle.kts`
   when the configured targets, source sets, or toolchain changed.

Renovate proposes the dependency updates. It never changes the profile marker, the API baseline,
or the coverage floor.

## Keeping the matrix green

Run these checks before opening a pull request that touches the build:

```sh
just test           # JVM tests, coverage, and the build-logic regression suite
just api            # public ABI against lib/api
just consumer       # staged publication and the independent consumer
just matrix         # the selected profile, both profile fixtures, and the published artifacts
just workflows-check
```

The Android profile additionally needs the SDK:

```sh
just android-sdk
just android-fixture
```

Every pull request runs the same lanes in CI. The `CI gate` job requires all of them, so a
skipped or cancelled lane fails the build.

## Verification expectations

The profile verification compares a model of the configured build with a literal expectation.
The expectation lives next to the model in
`build-logic/src/main/kotlin/verification-convention.gradle.kts` and covers the targets, the
source sets, the Android plugin and classpath, the Android host test task, the JUnit Platform
setup, the toolchain of every required test task, and the presence of the JUnit XML reports.

Change the expectation in the same commit as the build change that requires it, and keep the
model description in [ADR 0001](decisions/0001-library-profiles.md) in sync.

## Baselines

| Baseline | Path | Update command |
| --- | --- | --- |
| Public ABI | `lib/api/` | `gradle :lib:updateKotlinAbi` |
| Android ABI | `lib/api/android/` | `gradle -PverifyAndroid :android-library:updateKotlinAbi` |
| Coverage floor | root `build.gradle.kts` | edit the `minValue` bound |
| Action pins | `.github/pkl/actions.lock.yml` | update the SHA and the upstream tag together |
| Workflows | `.github/workflows/` | `just workflows` |

A baseline diff is a deliberate change. Review it like source code; an unreviewed baseline update
hides a breaking change.

## Architecture decisions

Record a decision that changes a template contract in `docs/decisions/`. A decision states the
status, the contract, the compatibility policy, and the alternatives. The current decisions are:

- [ADR 0001 — Library profiles and build conventions](decisions/0001-library-profiles.md)
- [ADR 0002 — Dependency version ownership](decisions/0002-dependency-version-ownership.md)
- [ADR 0003 — Gradle resource budget](decisions/0003-gradle-resource-budget.md)

## Release maintenance

The release pipeline is described in the [release runbook](releasing.md). Semantic-release owns
the version, the tag, and the notes; the publisher owns the Central deployment. Attach the last
already-published baseline tag to its original commit when migrating an existing library, and
resolve an outstanding Central upload before enabling the release job for the next version.

## Deprecating a template feature

1. Announce the replacement in the release notes of the next minor version.
2. Keep the old behaviour for one minor release and print a warning.
3. Remove it in the next major version and update the ADRs, the README, and the support matrix.

A removal that changes a public contract of the template needs a major release of the template
itself and a migration note in the README.
