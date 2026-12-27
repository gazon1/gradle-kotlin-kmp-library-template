# ADR 0002 — Dependency version ownership

**Status** Accepted

Declare explicit versions of third-party libraries, Gradle plugins, test tools,
and build logic dependencies in [the root Version Catalog](../../gradle/libs.versions.toml).
Share a `version.ref` when multiple aliases use the same release, such as the
Kotlin plugins or Netty modules. Use `alias(libs.plugins…)` for plugins and
`libs.…` for libraries. Convention plugins can access the same aliases through
Gradle's `VersionCatalogsExtension`.

The root build uses Gradle's automatic `libs` catalog. The included build imports
it in [build-logic/settings.gradle.kts](../../build-logic/settings.gradle.kts)
with `from(files("../gradle/libs.versions.toml"))`. Independent verification builds
can use a copy of the catalog staged by Gradle. Keep the checked-in catalog as the
sole source. Reserve `version` in `gradle.properties` for the project's own version.

## Settings and managed dependencies

Settings own plugin and dependency repositories and plugin resolution, including
mapping a plugin ID to a Maven module when needed. Such a mapping can forward an
already requested version. If a settings-time plugin cannot use the catalog,
record the Gradle limitation and the sole version declaration in this ADR, and
cover the exception in the policy task where possible. There are currently no
settings-time exceptions.

Dependencies may omit versions when a platform, BOM, constraint, plugin, or
other documented version-management mechanism supplies them. The `kotlin("test")`
and `kotlin("test-junit5")` helpers use the configured Kotlin plugin's library
version. `gradleTestKit()` comes from the Gradle distribution. The
`libs.junit.platform.launcher` alias omits a version because the JUnit Jupiter
dependency graph brings in the JUnit BOM on the test runtime classpath.

## Separate version settings

| Setting | Owner |
| --- | --- |
| Gradle distribution | `gradle/wrapper/gradle-wrapper.properties` |
| JDK used to run Gradle | `.java-version` and CI |
| JDK toolchain and JVM target | Build conventions |
| Android SDK and Build Tools | Android profile configuration and CI |
| Project version | `gradle.properties` |
| Version of an artifact staged for consumer verification | Publication verification build |
| GitHub Actions releases and digests | Workflow files |

## Updates and verification

Renovate's built-in Gradle manager reads plugin and library aliases in the
catalog. The Gradle Wrapper manager updates the distribution in the wrapper
properties. The GitHub Actions manager updates workflow tags and pinned
digests. Each manager operates on the corresponding source.
[Gradle manager](https://docs.renovatebot.com/modules/manager/gradle/),
[Gradle Wrapper manager](https://docs.renovatebot.com/modules/manager/gradle-wrapper/),
[GitHub Actions manager](https://docs.renovatebot.com/modules/manager/github-actions/)

Run `./gradlew verifyDependencyVersionPolicy` to check the catalog location and
build-logic import, inline versions in common Gradle declaration forms, and
version-named properties. Root `check` runs this task in CI. The task reads
build scripts and configuration files locally without resolving dependencies.
It recognizes ordinary declarations and skips comments and string examples.
It does not interpret arbitrary Kotlin or Groovy expressions, evaluate
computed coordinates, or verify how a versionless dependency resolves.
