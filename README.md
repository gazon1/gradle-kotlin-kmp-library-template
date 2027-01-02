# Kotlin Multiplatform Library Template

[![Build Status](https://img.shields.io/github/actions/workflow/status/gazon1/gradle-kotlin-kmp-library-template/build.yml?branch=main)](https://github.com/gazon1/gradle-kotlin-kmp-library-template/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)
[![Kotlin](https://img.shields.io/badge/kotlin-2.5-blue.svg?logo=kotlin)](https://kotlinlang.org)
[![JVM bytecode](https://img.shields.io/badge/JVM%20bytecode-17-green.svg)](https://jdk.java.net/17/)

Template for creating Kotlin Multiplatform libraries with testing, code quality, and documentation tooling.

## Quick start

Install [mise](https://mise.jdx.dev/getting-started.html), review and trust this checkout, then
install the pinned tools. This includes the `heavy` machine-wide build semaphore.

```bash
mise trust
mise install
just agent
```

For ordinary development, run `mise trust`, `mise install`, then `gradle build` in a
mise-activated shell (or use `mise exec -- gradle build`). Mise selects tool versions and sets the
project environment. Its `gradle` command wrapper routes Gradle through this worktree's `gw`.
`just agent` starts Codex with `mise exec -- codex`; Codex and its child commands inherit the same
PATH and environment. `mise exec -- codex` is an equivalent direct launch. `just agent-check`
checks prerequisites without installing or changing anything.

The `gw` launcher gives each worktree a private Gradle daemon
registry and Configuration Cache keystore while reusing Gradle distributions, dependency caches,
and installed toolchains from `~/.gradle` (or `GRADLE_SHARED_USER_HOME`). The POSIX launcher
requires `python3` for its standard-library-only home setup. Heavy gates local
builds through its machine-wide default pool. Heavy's initial two-command target can be selected
with `HEAVY_SLOTS=2` in the machine owner's shell; this setting is not stored in the repository.
Leave the pool and its state in Heavy's default machine-wide location. A waiting build reports its
owners; `heavy --status` shows current occupancy.

Set `GRADLE_USER_HOME` explicitly to bypass private-home setup when custom `gradle.properties` or
`init.d` settings are needed. User-level `~/.gradle/gradle.properties` and `init.d` files are not
copied into worktrees. `gw` still uses Heavy locally with an explicit home. CI uses its own
Gradle home and resource budget and skips Heavy's local queue. A bare `gradle` outside mise does
not guarantee the wrapper is active. `./gradlew` is a separate command and mise does not intercept
it; it can bypass isolation and Heavy. New worktrees may need `mise trust` before installation.

## Choose a library profile

Apply exactly one profile plugin in your library module. Set `gradle/library-profile.txt` to
the matching profile so that Pkl and the verification tasks select the same checks. The
[profile ADR](docs/decisions/0001-library-profiles.md) lists the supported contracts.

### JVM-only

The sample `:lib` uses this profile. It needs no Android SDK or Android Gradle Plugin.

```kotlin
plugins {
    id("kmp-jvm-library-convention")
}
```

Put portable code and tests in `commonMain` and `commonTest`. Use `jvmMain` and
`jvmTest` for JVM-specific code and tests. `gradle :lib:check` runs `jvmTest`
on JUnit Platform and requires JUnit XML results.

The original `kotlin-convention` ID also selects this profile.

### Android + JVM

Set `gradle/library-profile.txt` to `android-jvm`. Settings then enable the Google repository.
Point `ANDROID_HOME` to your Android SDK directory and run `just android-sdk`.

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
just android-sdk
```

The recipe also accepts `ANDROID_SDK_ROOT` when `ANDROID_HOME` is unset. GitHub Actions
uses the SDK directory provided by the runner. Mise installs the pinned
[Google Android CLI](https://developer.android.com/tools/agents/android-cli) on demand
using the checksum in `mise.lock`. The recipe reads the required package versions
from the Gradle catalog and passes them to `android sdk install`, which records the
SDK license during installation in non-interactive CI. The recipe logs the CLI
version, the SDK path, and the requested packages.

If the CLI reports a version from an older installation, set
`ANDROID_USER_HOME="$HOME/.android-kmp-template"` for the Android commands to use
a separate Android settings directory.

Replace the JVM profile plugin in `lib/build.gradle.kts`
with the three profile declarations below and keep the other library plugins.

```kotlin
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    id("kmp-android-jvm-library-convention")
}

kotlin {
    android {
        namespace = "com.example.mylibrary"
    }
}
```

The default Android namespace is the project's group and minSdk is 26.
Use `androidMain` for Android code and `androidHostTest` for Android unit tests.
The Android and JVM tests both run `commonTest`. The Android compilation and
`testAndroidHostTest` run as part of `check`, with no emulator required.

Regenerate workflows with `just workflows` and run `just android api consumer`.
With either library profile, run `just android-fixture` to check the Android + JVM fixture
and compile independent consumers against its staged artifacts. The command also runs the
Android ABI regression, which proves that an incompatible public API change fails the
Android profile.

#### Android runtime smoke test

On Linux x86_64, run `just android-sdk runtime` to include the catalog's pinned
`platform-tools` package. Then run `just android-apksim`. The command enables
experimental ApkSim, builds the fixture's instrumentation APK, and runs it on a
headless ApkSim instance.
The first run downloads the ApkSim pack. If the local ADB port is occupied, select
another with `APKSIM_PORT=5588 just android-apksim`.

CI uses the Android CLI pinned in [mise.toml](mise.toml) and ApkSim 0.1.0-bazel
(Android 17, API 37).
The runtime test checks Android framework calls in a running APK. Emulator or device
testing is still needed for Play Services, real hardware, and broader system behavior.
The required Android fixture job uploads JUnit XML, the instrumentation output, and
ApkSim diagnostics from `build/reports/android-apksim/` even when verification fails.

## Compiler and optional conventions

Both profiles use Kotlin language and API version 2.3, JVM bytecode 17 and
`JvmDefaultMode.ENABLE`. Extra warnings are enabled, warnings are allowed, and
explicit API mode is strict. Configure overrides with Kotlin's standard extension
or target DSL. Use `add` or `addAll` to combine compiler arguments.

```kotlin
kotlin {
    compilerOptions {
        allWarningsAsErrors.set(true)
        freeCompilerArgs.add("-opt-in=com.example.ExperimentalLibraryApi")
    }
}
```

Use `explicitApiWarning()` or set `explicitApi` to
`org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode.Disabled` to change the explicit
API policy. Keep JVM targets and toolchains aligned if you override the Java baseline.

Standalone ktlint owns formatting (`just lint`, `just format`). Detekt owns semantic analysis
(`just detekt`). Kotlin formatting uses the 100-column policy in `.editorconfig`.
Dokka remains available through its convention.
Add `id("netty-convention")` for the Netty test setup. To use Kotlin
serialization, apply `alias(libs.plugins.kotlin.serialization)` and add
`implementation(libs.kotlinx.serialization.json)` to the source set that uses it.
Apply `id("knit-convention")` to check and generate Markdown snippets. Apply
`id("publish-convention")` alongside Dokka for Maven Central publishing.
Local builds and tests require no publishing credentials.

## API, coverage, and published-artifact checks

- Root `check` enforces the [dependency version policy](docs/decisions/0002-dependency-version-ownership.md).
  Run `gradle verifyDependencyVersionPolicy` to check the policy on its own.
- `check` compares the public ABI to the checked-in `api/*.api` dumps using the
  Kotlin Gradle Plugin. For an intentional change, run `gradle :lib:updateKotlinAbi`
  or `gradle -PverifyAndroid :android-library:updateKotlinAbi`, then review and
  include the dump diff with the source change. Both profile dumps cover every
  published platform in the module and have no custom exclusions.
  The Kotlin Gradle Plugin's ABI validation API is still experimental, so the
  convention isolates the opt-in and the
  [profile ADR](docs/decisions/0001-library-profiles.md#abi-validation) records the decision.
- The required test tasks fail closed. A required task must complete successfully and its
  JUnit XML reports must contain executed, successful tests. Missing, empty, malformed, or
  failing reports fail the check, and `ignoreFailures` does not hide a failure. A skipped or
  excluded required task fails even when another task produced reports. A cancelled
  verification restores the interrupt status of the waiting thread and stops the check
  instead of reporting the required task as missing. The verification waits for the completion
  event of the required task without a deadline, because a late event is not a missing event;
  an excluded task never reports an event and therefore fails the check right away. The
  supported platforms write one JUnit XML report per test suite, so an aggregated
  `testsuites` document is rejected as a malformed report.
- The verification code derives its expectations from the project's own metadata: the published
  Maven coordinates, the production sources of the modules, and the JUnit XML reports of the
  required test tasks. Renaming the sample package, class, or test suite, or publishing under a
  different group or artifact, does not require changes to the build logic.
- The producer declares its Maven coordinates once in the `publishedCoordinates` extension. The
  publication, the staged repository, and the independent consumer all read that model, so the
  Gradle project name and the Maven artifact ID stay independent. The Maven publication plugin
  accepts the coordinates only once, so a producer that publishes under a different artifact ID
  declares it before it applies the publication convention. The verification compares the
  published identity with the verified coordinates and rejects a producer whose model disagrees
  with the artifacts it published.
- The root Kover aggregate measures only `:lib`. The production-only baseline
  before the migration was **82.61% line coverage** (19 of 23 lines). The existing
  **30%** verification floor remains required by `check` and the JVM CI job.
  CI retains the XML and HTML reports. Generate both locally with
  `gradle :koverXmlReport :koverHtmlReport`.
- Run `gradle verifyJvmProfile` or `gradle -PverifyAndroid verifyAndroidProfile`
  to build a profile and verify its test reports. The JVM check also verifies the
  production coverage reports.
- Run `just consumer` or `gradle -PverifyPublication verifyPublishedLibrary` to stage
  the selected library profile and build an independent consumer. With the JVM-only sample,
  add `-PverifyAndroid` to stage the Android + JVM fixture, run its JVM smoke test,
  and compile an Android consumer against its AAR. Both consumer
  builds verify KMP metadata, variant selection, and compile and runtime dependencies.
  The consumer check declares the Gradle and Java runtime it used, so an up-to-date result proves
  that the current runtime verified the artifacts. Declare another consumer JDK with
  `-PconsumerJavaVersion=17`; the check resolves the matching Java toolchain and records the
  runtime in the fingerprint of the published artifacts.
  Gradle removes the staging repository and consumer workspace after the run.
  Consumer test reports are retained in `build/consumer-reports/`.
- Run `gradle verifyRegressions` to execute the TestKit fixtures for required
  reports, failing tests, ABI, compiler arguments, and the production coverage boundary.
- The profile verification and the publication configuration are compatible with the Gradle
  Configuration Cache. Run `gradle verifyJvmProfile --configuration-cache` twice to see the stored
  entry reused. The Gradle TestKit regressions cover the same contract for the profile
  verification, the required test verification, the Android ABI verification, and the library
  check.
- Make **CI gate** a required status check for `main`. It requires the Android + JVM fixture
  lane for either library profile. With `android-jvm`, it also requires the Android build
  and host tests for `:lib`. Test report uploads are best-effort and the verification tasks
  fail when required reports are absent.
- Android jobs run `just android-sdk`. Only the ApkSim job also installs Platform Tools.
- The `dependency-submission` job requires Dependency Graph to be enabled in
  the repository's **Settings → Advanced Security**.
  [GitHub instructions](https://docs.github.com/en/code-security/how-tos/secure-your-supply-chain/secure-your-dependencies/enable-dependency-graph)

## CI tools and releases

Run `just` to list local recipes. Use `just workflows workflows-check` to regenerate and verify
workflows from Pkl. The action lock registry is the source of GitHub Actions SHAs. Use
`just release-policy release-dry-run` to test release behavior and preview the next version.
Review major updates against the [Kotlin compatibility table](https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html)
and run both profile and consumer checks before merging. The Gradle Wrapper owns the Gradle version,
the catalog owns Gradle dependencies, and `package-lock.json` pins Node's dependency graph.

Publication is opt-in. See the [release runbook](docs/releasing.md) for Maven Central and JitPack
configuration, verification, and recovery.

## Project structure

- `lib/` — Library sample, initially JVM-only
- `examples/` — JVM usage examples
- `docs/` — Dokka aggregation and architectural decisions
- `build-logic/` — Convention plugins
- `verification/` — Android + JVM sample fixture, independent consumers, and build regression checks

## License

MIT — see [LICENSE](LICENSE).
