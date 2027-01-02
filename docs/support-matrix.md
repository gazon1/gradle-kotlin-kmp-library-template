# Support matrix and known limitations

The template guarantees a fixed set of builds. This page lists what is verified, how, and what
is explicitly out of scope.

## Supported profiles

| Contract | JVM-only | Android + JVM |
| --- | --- | --- |
| Profile plugin | `kmp-jvm-library-convention` | `kmp-android-jvm-library-convention` |
| Profile marker | `gradle/library-profile.txt` = `jvm` | `gradle/library-profile.txt` = `android-jvm` |
| Targets | `jvm` | `jvm`, `android` |
| Production sources | `commonMain`, `jvmMain` | `commonMain`, `jvmMain`, `androidMain` |
| Test sources | `commonTest`, `jvmTest` | `commonTest`, `jvmTest`, `androidHostTest` |
| Required tests | `jvmTest` on JUnit Platform | `jvmTest` on JUnit Platform, `testAndroidHostTest` on JUnit 4 |
| Android SDK | not required | platform 36, build tools 36.0.0, minSdk 26, no emulator for host tests |
| Publications | KMP metadata, JVM JAR | KMP metadata, JVM JAR, one Android AAR |
| Toolchain | JDK 17 for compilation and tests, JDK 21 to run Gradle | same, plus AGP 9.4.1 |

Both profiles are documented in [ADR 0001](decisions/0001-library-profiles.md). The tested
combination is Gradle 9.8.1, Kotlin Gradle Plugin 2.5.0, AGP 9.4.1, JDK 21 runtime, and JDK 17
toolchain. The Kotlin language and API level default to 2.3.

## What each profile guarantees

| Guarantee | How it is verified | Fails when |
| --- | --- | --- |
| Expected targets and source sets | `verifyJvmProfile`, `verifyAndroidProfile` compare the configured model | a target, source set, or plugin is missing or unexpected |
| The Android plugin is absent from JVM-only builds | the model records whether the Android plugin is applied | the Android plugin is applied in a JVM-only build |
| Compilation succeeds | the profile task depends on the library build | a source file does not compile |
| Required tests ran and passed | `verifyJvmTestResults` and `verifyTestAndroidHostTestResults` require successful task outcomes and non-empty JUnit XML | a test task is skipped, cancelled, or reports no executed test |
| The public ABI matches the baseline | `checkKotlinAbi` compares the dumps in `lib/api/` | a public declaration is added, changed, or removed without a baseline update |
| Coverage measures production code only | the root Kover aggregate accepts `:lib` alone and `verifyProductionCoverage` inspects the XML and HTML reports | the aggregate includes another project or the library package is missing |
| The published artifacts are consumable | `verifyPublishedLibrary` stages the artifacts and builds an independent consumer | an artifact, variant, or metadata file is missing |
| The consumer resolves the expected variant and dependencies | the consumer asserts the selected variant, platform attribute, and dependency set | a variant is missing or an unexpected dependency appears |
| Custom compiler arguments survive the convention | the `compiler-arguments` fixture compiles with added opt-ins | a consumer option is dropped by the convention |
| The generated workflows match their source | `just workflows-check` regenerates and diffs the workflows, then lints the YAML and the action lock | a workflow drifts, an action pin is invalid, or the lock misses an entry |
| The publication credentials stay behind the release gate | the workflow policy test evaluates the Pkl sources and checks the trigger, the gate condition, the environment, and the secret holders of every job | a job can reach the credentials without the release gate |
| Every required CI lane succeeded | the `CI gate` job evaluates the lane results | a lane fails, is cancelled, or is skipped |

## Regression fixtures

| Fixture | Location | Contract |
| --- | --- | --- |
| JVM profile library | `lib/` | The shipped sample library of the selected profile. |
| JVM-only fixture library | `verification/jvm-library/` | The JVM profile conventions applied to an independent module without the Android plugin. |
| Android + JVM fixture library | `verification/android-library/` | The Android profile conventions applied to an independent module. |
| Published-artifact consumer | `verification/consumer/` | An independent Gradle build that resolves the staged artifacts. |
| Test results | `verification/fixtures/test-results/` | Failing, skipped, empty, and missing JUnit reports. |
| ABI | `verification/fixtures/abi/` | An unapproved public API change. |
| Compiler arguments | `verification/fixtures/compiler-arguments/` | Consumer compiler options applied around the convention. |
| Coverage | `verification/fixtures/coverage/` | The production-only coverage boundary. |
| Dependency version policy | `verification/fixtures/dependency-version-policy/` | Inline, duplicated, and unmanaged versions. |
| Optional conventions | `verification/fixtures/optional-conventions/` | A consumer without the opt-in conventions. |

The JVM-only fixture library is part of every build, so `check` keeps proving that the JVM
profile configures, compiles, tests, and validates its ABI without the Android plugin or an
Android SDK.

The build-logic regression suite runs the fixtures with the Gradle TestKit:

```sh
gradle verifyRegressions
```

## Running the matrix

`just matrix` verifies the selected profile, the JVM-only fixture, the staged publication, and
the independent consumer:

```sh
just matrix                 # The profile selected by gradle/library-profile.txt
just matrix -PverifyAndroid # The same checks plus the independent Android + JVM fixture
```

The ordinary matrix verifies the profile selected by `gradle/library-profile.txt`, the mandatory
JVM-only fixture, and the staged publications with their independent consumers. In the JVM-only
profile it needs no Android SDK.

`-PverifyAndroid` adds the independent Android + JVM fixture (`verification/android-library`)
to the matrix and stages that fixture instead of the selected library. It needs the Android SDK.
Run `just android-sdk` first, or use the `android-fixture` CI lane.

With the `android-jvm` profile the ordinary matrix also verifies the Android target and the host
tests of the selected library, because `verifyAndroidProfile` then checks `:lib` rather than the
independent Android fixture.

## Negative checks

| Scenario | Check |
| --- | --- |
| A test fails | The `test-results` fixture fails the required test task and the verification task. |
| A required report is missing, empty, or fully skipped | The `test-results` fixture fails the report verification. |
| An unapproved public API change | The `abi` fixture fails `checkKotlinAbi`. |
| A published artifact or variant is missing | `PublishedArtifactsTest` fails the artifact verification. |
| A consumer source file is removed between two runs | `ConsumerWorkspaceTest` fails when the removed file stays in the consumer workspace. |
| A consumer acquires an optional convention | The `optional-conventions` fixture and the consumer dependency check fail. |
| The generated workflows drift from their source | `scripts/check-workflow-drift.sh` fails the comparison. |
| The action lock misses an entry or an unpinned SHA | The Pkl generation fails. |
| A required CI lane fails, is cancelled, or is skipped | The `CI gate` job fails. |
| A pull request from a fork reaches the publication credentials | The workflow policy test fails. It evaluates the Pkl sources, so the check cannot be bypassed by reshaping the generated YAML. |

## Known limitations

- **One profile per repository.** The profile marker selects either the JVM-only or the
  Android + JVM build. A repository that needs both must keep its own module outside the
  template contract.
- **No Kotlin/Native targets.** iOS, macOS, Linux, and other native targets are not configured,
  tested, or published.
- **No application modules.** Android applications, Compose, and UI tests are out of scope. The
  template publishes libraries only.
- **Android host tests only.** `androidHostTest` runs on the host JVM. Device behaviour is
  covered by one ApkSim instrumentation smoke test on Linux x86_64; real devices, Play Services,
  and the wider Android system are not covered.
- **No coverage for the Android target.** The coverage floor applies to the JVM production code
  of the shipped sample library only.
- **One published module.** The example project, the build logic, and the verification fixtures
  are never published.
- **The coverage floor is a floor.** The `30%` rule fails below the threshold and never grows on
  its own. Raise it in the root `build.gradle.kts` when the library matures.
- **Central publishing needs an operator.** The release job reconciles an interrupted Central
  deployment with manual steps described in the [release runbook](releasing.md).
- **The Android runtime coverage is version pinned.** The pins move together with the tested
  toolchain; see [ADR 0001](decisions/0001-library-profiles.md).
