# External Pkl Gradle plugin readiness

Candidate: `dev.gazon1.pkl-kmp` `v0.1.1`, immutable commit
`eb9c3a5bc34c15fd7c2bc8af31ec2155dc9469ee`.
The JitPack implementation coordinate is
`com.github.gazon1:pkl-kotlin-gradle-plugin:v0.1.1`. JitPack's build log reports a
successful artifact build for this exact tag.

## Compatibility evidence

| Component | Template pin | Upstream verified matrix | Evidence |
| --- | --- | --- | --- |
| Gradle | 9.8.1 | 9.9.4 | Template wrapper and upstream release documentation |
| Kotlin Gradle Plugin | 2.5.0 | 2.5.0 | Version catalog and upstream release documentation |
| JDK | 21 Gradle runtime; 17 compilation toolchain | 21 | `mise.toml`, Gradle configuration and upstream release documentation |
| Android Gradle Plugin | 9.4.1 | 9.5.3 | Version catalog and upstream external consumer |
| Android SDK | API 36, build tools 36.0.0 | API 36, build tools 36.0.0 | Version catalog and upstream consumer script |
| Host | Linux CI | Linux | Upstream release documentation and output publication contract |

Upstream's documented support claims cover the combinations exercised by its CI.
Its release documentation identifies Gradle 9.9.4 / KGP 2.5.0 / JDK 21 / Linux for
JVM, and its external Android consumer adds AGP 9.5.3 and SDK 36. The template's
JVM-only candidate consumer resolves the JitPack artifact and passes generation and
Kotlin compilation on Gradle 9.8.1 / KGP 2.5.0 / JDK 21 without Android configuration.
The Android consumer also passes against the template's exact pins; the remaining
integration blocker is the template's strict explicit API compile policy below.

## Resolution and public contract

Plugin ID `dev.gazon1.pkl-kmp` maps through Gradle `resolutionStrategy` to the
implementation module. JitPack is restricted with `exclusiveContent` to exactly
`com.github.gazon1:pkl-kotlin-gradle-plugin`; Plugin Portal and Maven Central remain
available for other build plugins.

The v0.1.1 public DSL includes `pklCodegens.register` and `.named`, `modules`,
`rootModule`, `rootClass`, `outputDir`, `sourceSets`, `environment`, and
`propertiesFile`. The named `generate<Name>` task publishes the complete generated
bundle. Optional `fixtures { directory.set(...) }` creates explicit
`check<Name>Policy`, driven by a consumer-owned `scenarios.json` manifest. The
obsolete split generation task assumptions from v0.1.0 are not part of this contract.

The plugin starts the evaluator with only declared environment entries. A nonempty
host value takes precedence over a configured properties-file value; properties are
trimmed and absent values resolve to empty strings for approved names. Only effective
approved values affect generation inputs. Consumers own declarations, fallback file
location and keys, domain policy, and fixtures. The plugin rejects recognized secret
values and declarations.

## Output and execution limits

Generation builds a complete staged bundle and publishes it with same-filesystem
renames. A project-level OS file lock is held through build completion, including
cache restore and compilation. A concurrent Gradle invocation for the same project
fails with a retryable error; separate worktrees need separate project/build
directories. The documented target is Linux on a local filesystem that supports
atomic rename and exclusive OS locks. IDE readers may observe the brief replacement
gap. The lock file may remain after a build and should not be removed during builds.

JVM consumer evidence confirms the published runtime classpath has no Pkl/plugin
dependencies. The upstream Android consumer's `verifyConsumer` checks both Android
and JVM runtime graphs and generated source roots. These tools are build-time only.

## Decision: no-go for integration

The exact template-pinned Android + JVM consumer passed on Gradle 9.8.1, KGP 2.5.0,
AGP 9.4.1, JDK 21 and SDK 36. It generated both registrations, compiled Android and
JVM sources, ran the generated JVM consumer, and checked generated source roots and
both runtime graphs. Repeated execution reused Configuration Cache; after `clean`,
the Pkl bundles and Kotlin compilation restored from the build cache. The upstream
documented consumer also passed with its Gradle 9.9.4 / AGP 9.5.3 matrix, including
Configuration Cache reuse and build-cache restore.

The candidate still fails the template's actual compile contract. A local `:lib`
registration with the public profile schema generated `Library.kt` and `Environment.kt`,
then `:lib:compileKotlinJvm` failed with `NO_EXPLICIT_VISIBILITY_IN_API_MODE` on every
generated public declaration. The template enables strict Kotlin explicit API mode.
Turning it off or weakening it for the module would change an established library
contract, so this release is not approved for #43. No alternate immutable release has
been verified with this compiler contract. Keep the plugin migration gated until an
upstream release can generate sources compatible with strict explicit API mode, then
rerun this consumer check. Gradle, Kotlin and AGP baselines remain unchanged.
