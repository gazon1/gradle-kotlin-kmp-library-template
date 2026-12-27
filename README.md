# Kotlin Multiplatform Library Template

[![Build Status](https://img.shields.io/github/actions/workflow/status/gazon1/gradle-kotlin-kmp-library-template/build.yml?branch=main)](https://github.com/gazon1/gradle-kotlin-kmp-library-template/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)
[![Kotlin](https://img.shields.io/badge/kotlin-2.5-blue.svg?logo=kotlin)](https://kotlinlang.org)
[![JVM bytecode](https://img.shields.io/badge/JVM%20bytecode-17-green.svg)](https://jdk.java.net/17/)

Template for creating Kotlin Multiplatform libraries with testing, code quality, and documentation tooling.

## Quick start

Install [mise](https://mise.jdx.dev/getting-started.html) and trust this checkout. Mise supplies
the JDK 21 Gradle runtime, the JDK 17 toolchain, and the pinned CLI tools.

```bash
mise exec -- just setup
mise exec -- just build test
```

Run the commands below in a mise-activated shell, or prefix them with `mise exec --`.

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
`jvmTest` for JVM-specific code and tests. `./gradlew :lib:check` runs `jvmTest`
on JUnit Platform and requires JUnit XML results.

The original `kotlin-convention` ID also selects this profile.

### Android + JVM

Set `gradle/library-profile.txt` to `android-jvm`. Settings then enable the Google repository.
Install the Android platform and build tools declared in `gradle/libs.versions.toml`, and point
`ANDROID_HOME` to the SDK. Replace the JVM profile plugin in `lib/build.gradle.kts`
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

On Linux x86_64, install the [Google Android CLI](https://developer.android.com/tools/agents/android-cli)
and add `android` to `PATH`. Set `ANDROID_HOME` to an SDK with the catalog's Android
platform and Build Tools plus `platform-tools`. Run `just android-apksim` without
Android Studio or a running emulator. The command enables experimental ApkSim, builds
the fixture's instrumentation APK, and runs it on a headless ApkSim instance.
The first run downloads the ApkSim pack. If the local ADB port is occupied, select
another with `APKSIM_PORT=5588 just android-apksim`.

CI pins Android CLI 1.1.17205650 and ApkSim 0.1.0-bazel (Android 17, API 37).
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
  Run `./gradlew verifyDependencyVersionPolicy` to check the policy on its own.
- `check` compares the public ABI to the checked-in `api/*.api` dumps using the
  Kotlin Gradle Plugin. For an intentional change, run `./gradlew :lib:updateKotlinAbi`
  or `./gradlew -PverifyAndroid :android-library:updateKotlinAbi`, then review and
  include the dump diff with the source change. Both profile dumps cover every
  published platform in the module and have no custom exclusions.
- The root Kover aggregate measures only `:lib`. The production-only baseline
  before the migration was **82.61% line coverage** (19 of 23 lines). The existing
  **30%** verification floor remains required by `check` and the JVM CI job.
  CI retains the XML and HTML reports. Generate both locally with
  `./gradlew :koverXmlReport :koverHtmlReport`.
- Run `./gradlew verifyJvmProfile` or `./gradlew -PverifyAndroid verifyAndroidProfile`
  to build a profile and verify its test reports. The JVM check also verifies the
  production coverage reports.
- Run `just consumer` or `./gradlew -PverifyPublication verifyPublishedLibrary` to stage
  the selected library profile and build an independent consumer. With the JVM-only sample,
  add `-PverifyAndroid` to stage the Android + JVM fixture, run its JVM smoke test,
  and compile an Android consumer against its AAR. Both consumer
  builds verify KMP metadata, variant selection, and compile and runtime dependencies.
  Gradle removes the staging repository and consumer workspace after the run.
  Consumer test reports are retained in `build/consumer-reports/`.
- Run `./gradlew verifyRegressions` to execute the TestKit fixtures for required
  reports, failing tests, ABI, compiler arguments, and the production coverage boundary.
- Make **CI gate** a required status check for `main`. It requires the Android + JVM fixture
  lane for either library profile. With `android-jvm`, it also requires the Android build
  and host tests for `:lib`. Test report uploads are best-effort and the verification tasks
  fail when required reports are absent.
- Android jobs install the Android SDK packages declared in the catalog using the runner's SDK tools.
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
