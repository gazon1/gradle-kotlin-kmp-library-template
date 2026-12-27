# ADR 0001 — Library profiles and build conventions

**Status** Accepted

The template supports exactly two profiles. Both publish Kotlin Multiplatform metadata
and use JDK 17 toolchains for compilation and tests, with Java 17 JVM bytecode.
The checked Gradle runtime is JDK 25. The README badge describes the published JVM target,
while `.java-version` and CI select the Gradle runtime.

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

The supported build uses Gradle 9.5.1, Kotlin Gradle Plugin 2.4.21, JDK 25 to run
Gradle and JDK 17 to compile and test. Android additionally uses AGP 9.3.1.
The wrapper and version catalog pin the tested combination. Update the pins together when
their compatibility ranges require it and run both profiles, ABI checks and published-artifact checks.
The Kotlin language and API level defaults remain 2.3 independently of the compiler plugin version.

- Kotlin 2.4.21 supports Gradle through 9.7.0 and AGP through 9.3.1.
  The old Kotlin 2.3.21 pin lists Gradle through 9.3.0 and AGP through 9.0.0.
  [Kotlin compatibility table](https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html#version-compatibility)
- Gradle supports running on JDK 25 from 9.1.0. AGP 9.3 requires Gradle 9.5.0 and
  JDK 17 or later, and uses Build Tools 36.0.0.
  [Gradle Java compatibility](https://docs.gradle.org/9.5.1/userguide/compatibility.html#java)
  [AGP 9.3 compatibility](https://developer.android.com/build/releases/agp-9-3-0-release-notes#compatibility)

## Convention boundaries

- The profile plugins share Kotlin compiler, explicit API, test execution/reporting and
  ABI validation defaults. Apply exactly one profile to a library.
- Detekt, Spotless and Dokka are baseline conventions in the template library and can be
  applied separately. The published library baseline includes only dependencies that its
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
