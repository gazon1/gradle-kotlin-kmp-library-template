# Kotlin Multiplatform Library Template

[![CI](https://img.shields.io/github/actions/workflow/status/gazon1/gradle-kotlin-kmp-library-template/build.yml?branch=main)](https://github.com/gazon1/gradle-kotlin-kmp-library-template/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

Create a Kotlin Multiplatform library that publishes JVM artifacts and optionally an Android AAR. The Gradle build runs on the JDK pinned in `mise.toml` and targets JVM 17 bytecode.

## Quick start

Install [mise](https://mise.jdx.dev/getting-started.html), clone your repository, and run:

```sh
mise trust
mise exec -- just setup
mise exec -- just build test
```

The Gradle Wrapper downloads the pinned Gradle distribution. You can also use `mise exec -- ./gradlew check`.

## Library profiles

`gradle/library-profile.txt` selects the profile for Gradle and generated CI. The template starts with `jvm`. The JVM build requires no Android SDK or Android Gradle Plugin.

To include Android, install the SDK platform specified by `android-compile-sdk` in `gradle/libs.versions.toml`, accept the SDK licenses, and set `ANDROID_HOME`. Then run:

```sh
printf '%s\n' android-jvm > gradle/library-profile.txt
mise exec -- ./gradlew :lib:updateKotlinAbi
mise exec -- just workflows android api consumer
```

Commit the updated profile, ABI dump, and generated workflows together. Use `lib/src/androidMain` for Android code and `lib/src/androidHostTest` for Android host tests. The Android lane runs the shared tests on the Android host test target and compiles the AAR. The JVM lane runs shared and JVM-specific tests on JUnit Platform.

## Local commands and CI

Run these commands under `mise exec --`, or activate mise in your shell first. Use `just`
to list the recipes. The shortcuts also have module forms, such as `just tests::jvm` and
`just pkl-workflows::check`.

| Command | What it checks or builds |
| --- | --- |
| `just build` | Library JVM JAR and example distribution |
| `just test` | JVM and example tests, required JUnit XML reports, and production coverage |
| `just android` | Android AAR and host tests with required JUnit XML reports |
| `just lint` / `just format` | Standalone ktlint check / formatting. Kotlin line length is 100 columns |
| `just detekt` | Detekt semantic analysis of Kotlin sources |
| `just api` | Kotlin binary API against the committed profile baseline |
| `just consumer` | Publish to an isolated file repository and resolve the artifact from a separate Gradle build |
| `JITPACK_VERSION=vX.Y.Z mise exec -- just verify-jitpack` | Verify an immutable JitPack tag from a clean consumer |
| `just coverage` | Required Kover verification and HTML/XML reports in `build/reports/kover` |
| `just docs` | Dokka HTML in `docs/public/apidocs` |
| `just workflows` / `just workflows-check` | Regenerate workflow YAML / check drift, policy tests, actionlint, and YAML validation |
| `just release-policy` / `just release-dry-run` | Test release rules and recovery / preview the selected version and notes |
| `just publish` | Publish the development version to Maven Local without credentials |

Require the GitHub Actions check named **CI gate** in the `main` branch protection or ruleset. The gate requires every lane for the selected profile to succeed. The test lanes retain JUnit XML and available coverage reports through GitHub Actions artifacts. Kover counts only `:lib`. The JVM baseline is 86.4% instruction coverage (133 of 154 instructions) and the configured floor is 30%. To accept a deliberate ABI change, run `mise exec -- ./gradlew :lib:updateKotlinAbi` and review the API diff.

Dependency graph submission runs only on pushes to `main`. It has its own `contents: write` token because GitHub requires that permission for submissions. See the [Gradle action documentation](https://github.com/gradle/actions/blob/main/docs/dependency-submission.md).

## Toolchain and updates

- `mise.toml` pins the build JDK and external CLI versions used locally and in CI.
- `gradle/wrapper/gradle-wrapper.properties` pins Gradle and its distribution checksum.
- `gradle/libs.versions.toml` pins Kotlin, AGP, SDK API level and Gradle dependencies.
- `package.json` and `package-lock.json` pin the Node release tools. CI uses `npm ci --ignore-scripts`.
- `.github/pkl` owns the workflow sources. The action lock records a full SHA and upstream tag for each action. After an action lock change, run `mise exec -- just workflows workflows-check` and commit the generated YAML.

Renovate tracks the wrapper, version catalog, Gradle plugins, mise tools, Node packages, and action lock. It only automerges AssertJ patch updates for the JVM examples after checks pass. Configure **CI gate** as required on `main` before enabling automerge.

Review major updates manually. Check the release notes and the [Kotlin/Gradle/AGP compatibility table](https://kotlinlang.org/docs/gradle-configure-project.html#apply-the-plugin) before changing the pins. Run the JVM and Android+JVM lanes, regenerate and inspect any ABI or workflow changes, and run `just release-policy release-dry-run`. Update the wrapper with `./gradlew wrapper --gradle-version <version> --gradle-distribution-sha256-sum <sha256>` and run the new wrapper task again so its scripts and JAR use the new version.

## Releases

Publication is opt-in. The same semantic-release tag can be published through Maven Central, JitPack, or both.
See the [release runbook](docs/releasing.md) for setup, dependency coordinates, and recovery.

## License

[MIT](LICENSE)
