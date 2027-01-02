# Kotlin Multiplatform Library Template

[![Build Status](https://img.shields.io/github/actions/workflow/status/gazon1/gradle-kotlin-kmp-library-template/build.yml?branch=main)](https://github.com/gazon1/gradle-kotlin-kmp-library-template/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)
[![Kotlin](https://img.shields.io/badge/kotlin-2.5-blue.svg?logo=kotlin)](https://kotlinlang.org)
[![JVM bytecode](https://img.shields.io/badge/JVM%20bytecode-17-green.svg)](https://jdk.java.net/17/)

Template for creating Kotlin Multiplatform libraries with testing, code quality, and documentation tooling.

## Documentation

| Guide | Purpose |
| --- | --- |
| [Bootstrap a library](docs/bootstrap.md) | Create a repository, choose a profile, set coordinates, and configure CI and releases. |
| [Support matrix](docs/support-matrix.md) | Verified contracts, regression fixtures, and known limitations. |
| [Maintenance contract](docs/maintenance.md) | Ownership, toolchain updates, baselines, and decision records. |
| [Release runbook](docs/releasing.md) | Maven Central and JitPack setup, publication, and recovery. |
| [Decisions](docs/decisions/) | Architecture decision records for the profiles, dependency ownership, and the Gradle budget. |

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
and compile independent consumers against its staged artifacts.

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
- The root Kover aggregate measures only `:lib`. The production-only baseline
  covers the production code of the library only. The **30%** verification floor
  is required by `check` and the JVM CI job; raise the bound in the root
  `build.gradle.kts` when the library grows.
  CI retains the XML and HTML reports. Generate both locally with
  `gradle :koverXmlReport :koverHtmlReport`. Run `gradle verifyProductionCoverage`
  to check on its own that the report covers the library and no other project.
- Run `gradle verifyJvmProfile` to build the selected profile and verify its
  targets, source sets, plugin application, and test tasks. Run
  `gradle -PverifyAndroid verifyAndroidProfile` for the Android + JVM profile.
- Run `just consumer` or `gradle -PverifyPublication verifyPublishedLibrary` to stage
  the selected library profile and build an independent consumer. With the JVM-only sample,
  add `-PverifyAndroid` to stage the Android + JVM fixture, run its JVM smoke test,
  and compile an Android consumer against its AAR. Both consumer
  builds verify KMP metadata, variant selection, and compile and runtime dependencies.
  Gradle removes the staging repository and consumer workspace after the run.
  Consumer test reports are retained in `build/consumer-reports/`.
- Run `gradle verifyRegressions` to execute the TestKit fixtures for required
  reports, failing tests, ABI, compiler arguments, and the production coverage boundary.
- Run `gradle verifyJvmFixtureProfile` to verify the JVM-only fixture library. The fixture
  applies the profile conventions to an independent module, so the JVM profile is proven to
  configure and build without the Android plugin or an Android SDK.
- Run `just matrix` to verify the selected profile, the JVM-only fixture, the staged
  publication, and the independent consumer in one run. Add `-PverifyAndroid` to also verify
  the independent Android + JVM fixture; that run needs the Android SDK.
- Make **CI gate** a required status check for `main`. It requires the Android + JVM fixture
  lane for either library profile. With `android-jvm`, it also requires the Android build
  and host tests for `:lib`. Test report uploads are best-effort and the verification tasks
  fail when required reports are absent.
- Android jobs run `just android-sdk`. Only the ApkSim job also installs Platform Tools.
- The `dependency-submission` job requires Dependency Graph to be enabled in
  the repository's **Settings → Advanced Security**.
  [GitHub instructions](https://docs.github.com/en/code-security/how-tos/secure-your-supply-chain/secure-your-dependencies/enable-dependency-graph)

## Local commands and CI

Run `just` to list every recipe. The recipes below are the same checks CI runs.

| Command | Checks | CI lane |
| --- | --- | --- |
| `just build` | Library JAR and example distribution | `jvm-build` |
| `just test` | JVM and example tests, coverage floor, build-logic regression suite | `tests` |
| `just api` | Public ABI against `lib/api/` | `api` |
| `just consumer` | Staged publication and an independent consumer build | `consumer` |
| `just matrix` | The selected profile, the JVM-only fixture, and the published artifacts | `tests`, `consumer` |
| `just coverage` | Production coverage floor, XML and HTML reports | `tests` |
| `just lint` | ktlint formatting | `ktlint` |
| `just detekt` | Detekt analysis | `detekt` |
| `just workflows-check` | Workflow drift, action lock, publication policy, and YAML lint | `workflow-validation` |
| `just release-policy` | Release policy tests | `release-policy` |
| `just android` | Android build and host tests | `android` (Android profile only) |
| `just android-fixture` | Android fixture and its independent consumers | `android-fixture` |
| `just release-dry-run` | Preview the next version and release notes | manual dispatch |

The **CI gate** job requires every lane. A lane that fails, is cancelled, or is skipped makes
the gate fail, so the gate must be a required status check on `main`.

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
- `docs/` — Guides, Dokka aggregation, and architectural decisions
- `build-logic/` — Convention plugins
- `verification/` — Profile fixtures, independent consumers, and build regression checks
- `.github/pkl/` — Sources of the generated GitHub Actions workflows and the action lock

## Unsupported by design

The template covers library modules with the two supported profiles. It does not cover
application modules, Compose or UI tests, Kotlin/Native targets such as iOS or macOS, a device
test matrix beyond the Android runtime smoke test, or publishing the example, build-logic, and
verification projects. The [support matrix](docs/support-matrix.md) lists every verified contract
and the remaining limitations.

## License

MIT — see [LICENSE](LICENSE).
