# Kotlin Multiplatform Library Template

[![Build Status](https://img.shields.io/github/actions/workflow/status/kpavlov/gradle-kotlin-kmp-library-template/build.yml?branch=main)](https://github.com/kpavlov/gradle-kotlin-kmp-library-template/actions)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)
[![Kotlin](https://img.shields.io/badge/kotlin-2.4-blue.svg?logo=kotlin)](https://kotlinlang.org)
[![JVM bytecode](https://img.shields.io/badge/JVM%20bytecode-17-green.svg)](https://jdk.java.net/17/)

Template for creating Kotlin Multiplatform libraries with testing, code quality, and documentation tooling.

## Quick start

Install JDK 25 for Gradle and JDK 17 for compilation and tests. Set `JAVA_HOME`
to JDK 25. Set `JDK_17` to your JDK 17 installation if Gradle does not already detect it.

```bash
./gradlew build
```

## Choose a library profile

Apply one profile in your library module. The [profile ADR](docs/decisions/0001-library-profiles.md)
lists the supported source sets, publications, and toolchain versions.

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

Add `google()` to both `pluginManagement.repositories` and
`dependencyResolutionManagement.repositories` in settings. Install Android SDK
Platform 36 and Build Tools 36.0.0, and point `ANDROID_HOME` to the SDK.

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

The repository keeps its Android verification fixture opt-in. Run
`./gradlew -PverifyAndroid :android-library:check` to try it.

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

Detekt, Spotless, and Dokka are available through their respective conventions.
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
- Run `./gradlew -PverifyPublication verifyPublishedLibrary` to stage the JVM
  publication in a temporary Maven repository and build an independent JVM consumer.
  Add `-PverifyAndroid` to stage the Android + JVM publication, run its JVM smoke
  test, and compile an Android consumer against the published AAR. Both consumer
  builds verify KMP metadata, variant selection, and compile and runtime dependencies.
  Gradle removes the staging repository and consumer workspace after the run.
  Consumer test reports are retained in `build/consumer-reports/`.
- Run `./gradlew verifyRegressions` to execute the TestKit fixtures for required
  reports, failing tests, ABI, compiler arguments, and the production coverage boundary.
- CI runs both profile checks and retains the producer test reports even when a
  build fails. In GitHub branch rules, select `Build (jvm)` and
  `Build (android-jvm)` to require both jobs before merging.
- The Android CI job sets up the SDK command-line tools and accepts SDK licenses
  before installing the required packages.
- The `dependency-submission` job requires Dependency Graph to be enabled in
  the repository's **Settings → Advanced Security**.
  [GitHub instructions](https://docs.github.com/en/code-security/how-tos/secure-your-supply-chain/secure-your-dependencies/enable-dependency-graph)

## Project structure

- `lib/` — JVM-only sample library
- `examples/` — JVM usage examples
- `docs/` — Dokka aggregation and architectural decisions
- `build-logic/` — Convention plugins
- `verification/` — Android + JVM sample fixture, independent consumers, and build regression checks

## License

MIT — see [LICENSE](LICENSE).
