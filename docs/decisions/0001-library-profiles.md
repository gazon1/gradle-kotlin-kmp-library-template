# ADR 0001 — Library profiles and build conventions

**Status** Accepted

The template supports exactly two profiles. Both publish Kotlin Multiplatform metadata
and use JDK 17 toolchains for compilation and tests, with Java 17 JVM bytecode.
The checked Gradle runtime is JDK 21. The README badge describes the published JVM target,
while `mise.toml` selects the Gradle runtime and the JDK 17 toolchain.

| Contract | JVM-only | Android + JVM |
| --- | --- | --- |
| Profile plugin | `kmp-jvm-library-convention` | `kmp-android-jvm-library-convention` |
| Targets | `jvm` | `jvm`, `android` |
| Production sources | `commonMain`, `jvmMain` | `commonMain`, `jvmMain`, `androidMain` |
| Test sources | `commonTest`, `jvmTest` | `commonTest`, `jvmTest`, `androidHostTest` |
| Required tests under `check` | `jvmTest` on JUnit Platform | `jvmTest` on JUnit Platform plus `testAndroidHostTest` on JUnit 4 |
| Android SDK | None | Platform 36, Build Tools 36.0.0, minSdk 26. Host tests need no emulator. |
| Maven publications | Root KMP metadata and JVM JAR | Root KMP metadata, JVM JAR and single Android AAR |

`commonTest` is compiled and executed by every platform test listed for the profile.
Android host tests compile the actual Android target against the SDK and run its unit tests
on the host JVM. Device tests, iOS/Native, arbitrary target configuration, and application-specific
configuration including Compose and UI tests are outside the template's scope.

## Compatibility policy

The supported build uses Gradle 9.8.1, Kotlin Gradle Plugin 2.5.0, JDK 21 to run
Gradle and JDK 17 to compile and test. Android additionally uses AGP 9.4.1.
The wrapper and version catalog pin the tested combination. Update the pins together when
their compatibility ranges require it and run both profiles, ABI checks and published-artifact checks.
The Kotlin language and API level defaults remain 2.3 independently of the compiler plugin version.

- Kotlin 2.5.0 supports Gradle 8.14 through 9.8.1 and AGP 8.8.2 through 9.4.1.
  [Kotlin compatibility table](https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html#version-compatibility)
- Gradle supports running on JDK 21 from 8.5. AGP 9.4 requires Gradle 9.6.0 and
  JDK 17 or later, and uses Build Tools 36.0.0.
  [Gradle Java compatibility](https://docs.gradle.org/9.8.1/userguide/compatibility.html#java)
  [AGP 9.4 compatibility](https://developer.android.com/build/releases/agp-9-4-0-release-notes#compatibility)

## ABI validation

The profile conventions enable the Kotlin Gradle Plugin's built-in `abiValidation`. The API is
experimental, so every reference to `ExperimentalAbiValidation` and `abiValidation` is isolated in
`build-logic/src/main/kotlin/AbiValidation.kt`, and library build files never opt in themselves.
Each profile keeps its own baseline per published target, so the JVM and the Android + JVM profile
have independent API dumps. An incompatible public API change must fail the ABI check in both
profiles. The TestKit regressions prove that a removed public function fails the ABI check of the
JVM profile and of the Android + JVM profile.

The first-party implementation is preferred over the standalone Kotlin Binary Compatibility
Validator, whose maintainers state that it is in maintenance mode and that new functionality moves
into the Kotlin Gradle Plugin.
[KGP binary compatibility validation](https://kotlinlang.org/docs/gradle-binary-compatibility-validation.html)
[Binary Compatibility Validator](https://github.com/Kotlin/binary-compatibility-validator)

Kotlin plugin updates must run the full ABI regression path and require review of intentional
dump-format or baseline changes. Re-evaluate this decision when the plugin marks the API stable or
changes its compatibility contract.

## Consumer verification runtime

The published-artifact consumer check runs an independent Gradle build through the Tooling API.
The Gradle version and the Java runtime of that build are declared task inputs, so an up-to-date
result proves that the current runtime verified the published artifacts. The runtime defaults to
the runtime of the producer build. `-PconsumerJavaVersion` declares a different consumer JDK and
resolves the matching Java toolchain, so the declared version always describes the installation
the consumer build runs on. The producer writes the declared runtime to a fingerprint file that
the consumer check consumes, so a changed runtime invalidates the up-to-date result. The
machine-specific installation and user-home paths stay out of the relocatable task inputs.

## Required test contract

Each profile declares its required test tasks under `check`. A required task must complete
successfully in the current build, and its JUnit XML reports must contain executed, successful
tests. The completion is observed through Gradle build events instead of a task graph callback,
so the verification stays compatible with the Gradle configuration cache. A required task that
never completes, because it was excluded, fails the check without waiting for an event that
cannot arrive. A cancelled verification is not a missing report: the wait restores the interrupt
status of the waiting thread and stops the check, so a cancelled build never continues as an
ordinary failed verification. The report validation has a single implementation, so both profiles
reject the same broken reports.

The wait for the completion event has no deadline. The build events are delivered
asynchronously, so the required test task has already finished when the verification task starts
and the event only has to arrive; a deadline would turn a late delivery into a false failure.
Gradle publishes no event that reports the end of the build, so a required task that neither
completes nor is excluded keeps the verification waiting until the build is cancelled. Only the
command line can exclude a task, so the excluded task names of the start parameter decide whether
a completion event can arrive at all. The build service that records the events lives in the
current build, so a repeated verification never reuses the outcome of an earlier build.

The supported platforms write one JUnit XML report per test suite, so the report validation
reads a `testsuite` document. An aggregated `testsuites` document is not part of the contract and
is rejected as a malformed report.

## Published coordinates

A producer declares its Maven coordinates in the `publishedCoordinates` extension. The publication
convention, the publication identity, the staged verification repository, and the independent
consumer read that model, so the verification never reconstructs the coordinates from the Gradle
project name. The project path selects the producer of the verified profile, while the Maven
artifact ID stays independent of that path. The Maven publication plugin accepts the coordinates
only once per build, so a producer that publishes under a different artifact ID declares it
before it applies the publication convention. The verification compares the published identity
with the verified coordinates, so a producer whose model disagrees with its published artifacts
fails the check instead of verifying an artifact that was never published.

## Convention boundaries

- The profile plugins share Kotlin compiler, explicit API, test execution/reporting and
  ABI validation defaults. Apply exactly one profile to a library.
- Detekt and Dokka are baseline conventions in the template library and can be
  applied separately. Standalone ktlint handles formatting. The published library baseline includes only dependencies that its
  code uses or Kotlin supplies by default. Test tools belong on test configurations.
- Netty, serialization, Knit (for Markdown snippets), and Maven Central publication are
  opt-ins. Local publication verification uses an isolated Maven repository and requires
  no Central credentials. Production coverage verification belongs to the template build.

## Alternatives considered

A single profile with an Android flag inside its plugin would make the target contract
implicit. Unconditional AGP would add an Android plugin dependency to JVM-only builds.
The Android-KMP library plugin provides the single Android publication directly and avoids
the deprecated legacy Android library configuration.
[Android-KMP plugin guide](https://developer.android.com/kotlin/multiplatform/plugin)

Compiling everything with JDK 25 and setting only `jvmTarget` to 17 would still expose
JDK 25 APIs during JVM compilation. The JDK 17 toolchain tests and compiles against the
library's stated JVM runtime baseline. Moving published bytecode to 25 would raise that
baseline.
