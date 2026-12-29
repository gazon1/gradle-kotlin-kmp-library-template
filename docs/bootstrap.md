# Bootstrap a library from the template

This guide turns the template into your own library. It lists every file that must change,
the checks that must pass, and the repository settings that CI and releases depend on.
The template contract itself is described in the [README](../README.md); the supported
combinations and their limits are in the [support matrix](support-matrix.md).

## 1. Create the repository

Use the **Use this template** action on the template repository, or the GitHub CLI:

```sh
gh repo create my-library --template gazon1/gradle-kotlin-kmp-library-template
```

Create a public repository if you want JitPack or Central Portal to build it. A private
repository publishes to Central but not to JitPack.

## 2. Install the pinned tools

The repository pins every tool through [mise](https://mise.jdx.dev/getting-started.html).

```sh
mise trust
mise install
just agent-check
```

`just agent-check` only inspects the environment. `mise install` downloads the pinned JDKs,
Gradle tooling, Node tools, and the machine-wide build semaphore. Run Gradle through the
`gradle` command of a mise-activated shell so the private Gradle home and the build queue
apply. Do not use a bare `./gradlew`; it bypasses both.

## 3. Choose a profile

The template supports exactly one library profile at a time. Both publish Kotlin Multiplatform
metadata and compile and test with a JDK 17 toolchain.

| | JVM-only | Android + JVM |
| --- | --- | --- |
| Profile plugin | `kmp-jvm-library-convention` | `kmp-android-jvm-library-convention` |
| Targets | `jvm` | `jvm`, `android` |
| Android SDK | not required | required, pinned platform and build tools |

Set the profile marker first, because the generated CI workflows, the verification tasks, and
the dependency repositories all read it:

```sh
printf 'jvm\n' > gradle/library-profile.txt
```

Use `android-jvm` for the Android profile. Then apply the matching plugin in your library
module. Keep every other plugin in the module.

```kotlin
// JVM-only
plugins {
    id("kmp-jvm-library-convention")
}
```

```kotlin
// Android + JVM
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

The Android profile also needs the Google Maven repository. `settings.gradle.kts` adds it when
`gradle/library-profile.txt` contains `android-jvm`, so no other change is required. Point
`ANDROID_HOME` at your SDK directory and install the pinned packages with `just android-sdk`.

Switching profiles later means editing `gradle/library-profile.txt`, the module plugins, the
source sets, and the API baseline. Run `just workflows` afterwards; the generated CI lanes
depend on the profile.

## 4. Set coordinates and metadata

`gradle.properties` owns the published coordinates:

```properties
group=com.example.mylibrary
version=0.1.0-SNAPSHOT
pomUrl=https://github.com/yourname/mylibrary
pomDeveloperId=yourname
pomDeveloperName=Your Name
```

| Property | Meaning |
| --- | --- |
| `group` | Maven group of every publication and the default Android namespace. |
| `version` | Development version. The release pipeline replaces it with the semantic-release version. |
| `pomUrl` | Project URL in the POM and the developer URL. The release job also reads the commit SHA from this URL. |
| `pomDeveloperId`, `pomDeveloperName` | POM developer metadata. Central Portal requires a real developer id. |

The artifact id is the Gradle project name of the library module. The template publishes the
module `lib` as `lib`, `lib-jvm`, and, for the Android profile, `lib-android`. Rename the module
directory and the project path when you rename the artifact, and update the POM metadata that
the `publish-convention` plugin writes. Keep the root project name in `settings.gradle.kts` in
sync with the repository name; JitPack derives coordinates from it.

The dependency version policy rejects inline versions. Declare every dependency and plugin
version in `gradle/libs.versions.toml` and use `libs` aliases.

### Required substitutions

These literals name the template. Replace them with your own values.

| Literal | Location | Replace with |
| --- | --- | --- |
| `com.example.library` | `gradle.properties`, `verification/consumer/settings.gradle.kts` | your group |
| `yourusername`, `Your Name` | `gradle.properties` | your developer id and name |
| `kotlin-kmp-library` | `settings.gradle.kts` | your repository name |
| `lib` | the library module path and directory | your artifact id |
| `com.example.library.Calculator` | `build-logic/src/main/kotlin/verification-convention.gradle.kts` | your test suite and production class |
| `com.example.mylibrary` | the Android namespace | your Android namespace |
| `com.github.gazon1.gradle-kotlin-kmp-library-template` | `docs/releasing.md` | your JitPack coordinates |

## 5. Replace the sample code

The template ships a `Calculator` sample to prove the conventions work.

1. Replace `lib/src/**` with your own sources and `lib/src/commonTest` with your own tests.
2. Update the API baseline. The dumps live in `lib/api/`. Run
   `gradle :lib:updateKotlinAbi` and review the diff before committing it.
3. Update the verification expectations that name the sample. The profile verification expects
   the suite `TEST-com.example.library.CalculatorTest.xml` and the class
   `com/example/library/Calculator` in the coverage report. Both live in
   `build-logic/src/main/kotlin/verification-convention.gradle.kts`.
4. Update the sample consumers in `verification/consumer` if the published API changes, and the
   fixtures in `verification/jvm-library`, `verification/android-library`, and
   `verification/fixtures`.
5. Update `examples/` to demonstrate the public API of your library.

The dependency version policy, the ABI baseline, and the coverage floor are the contracts that
survive the rename. Everything else in the sample is yours to delete.

## 6. Verify locally

| Command | Checks |
| --- | --- |
| `just build` | Builds the library JAR and the example distribution. |
| `just test` | Runs the JVM and example tests, the coverage floor, and the build-logic regression suite. |
| `just api` | Compares the public ABI with `lib/api/`. |
| `just coverage` | Verifies the production coverage floor and writes the XML and HTML reports. |
| `just consumer` | Publishes to a local staging repository and builds an independent consumer against the artifacts. |
| `just matrix` | Verifies the selected profile, both profile fixtures, and the published artifacts. |
| `just lint`, `just detekt` | Formatting and static analysis. |
| `just workflows-check` | Regenerates the workflows from Pkl and fails on drift or an invalid action pin. |
| `just android-fixture` | Android profile only: builds the Android fixture and its independent consumers. |

`just consumer` needs no publication credentials. It stages the artifacts in
`build/tmp/verifyPublishedLibrary/` and removes them afterwards. The consumer reports are kept
in `build/consumer-reports/`.

## 7. Configure CI

The workflows are generated from Pkl. Edit `.github/pkl/*.pkl` and run `just workflows` instead
of editing `.github/workflows/*.yml` by hand; the drift check fails otherwise.

1. Make **CI gate** a required status check for `main`. The gate fails when any required lane
   fails, is cancelled, or is skipped.
2. Enable the dependency graph in **Settings → Advanced Security** so the dependency submission
   job can run.
3. Keep `persist-credentials` disabled. The template disables it in every checkout.
4. Set the repository variable `RELEASE_ENABLED=true` only after the gate is required.

The lanes are `tests`, `jvm-build`, `android-fixture`, `ktlint`, `detekt`, `api`, `consumer`,
`workflow-validation`, and `release-policy`. The Android profile adds the `android` lane.
Untrusted fork pull requests run the same lanes without publication credentials.

## 8. Configure releases

Publication is opt-in and runs only for a trusted push to `main` after the CI gate succeeds.
See the [release runbook](releasing.md) for the full procedure.

1. Claim your Maven namespace in [Central Portal](https://central.sonatype.org/publish/requirements/).
2. Create a GitHub environment named `maven-central` restricted to protected `main`.
3. Add the environment secrets `MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD`,
   `MAVEN_SIGNING_KEY`, and `MAVEN_SIGNING_PASSWORD`.
4. Optionally set `JITPACK_ENABLED=true` for a JitPack channel and `MAVEN_CENTRAL_ENABLED=false`
   to disable Central.
5. Preview the first release with `just release-dry-run` before enabling `RELEASE_ENABLED`.

## Bootstrap checklist

- [ ] Repository created from the template, public if JitPack or Central Portal must build it.
- [ ] `mise trust`, `mise install`, and `just agent-check` succeed.
- [ ] `gradle/library-profile.txt` matches the profile plugin applied in the library module.
- [ ] Android profile only: `ANDROID_HOME` is set and `just android-sdk` installs the pinned packages.
- [ ] `group`, `version`, `pomUrl`, `pomDeveloperId`, and `pomDeveloperName` in `gradle.properties` are set.
- [ ] Artifact id, module path, and the root project name match the intended coordinates.
- [ ] Sample sources, tests, examples, and API dumps are replaced and the ABI dump is regenerated.
- [ ] Verification expectations that name the sample are updated.
- [ ] `just build`, `just test`, `just api`, `just coverage`, and `just consumer` pass.
- [ ] `just workflows` regenerated after profile or workflow changes.
- [ ] **CI gate** is a required status check on `main` and the dependency graph is enabled.
- [ ] Central namespace claimed, `maven-central` environment created, and release secrets set.
- [ ] `just release-dry-run` previews the expected version and notes.

## Unsupported by design

The template does not cover application modules, Compose or UI tests, iOS, Native, or other
Kotlin/Native targets, a device test matrix beyond the Android runtime smoke test, or publishing
the example, build-logic, and verification projects. The [support matrix](support-matrix.md) lists
the limits of each profile.
