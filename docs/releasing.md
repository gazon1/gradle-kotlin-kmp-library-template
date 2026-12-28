# Release a library

Semantic-release owns the version, `v${version}` tag, and generated notes. Maven publication uses that version instead of the development snapshot in `gradle.properties`. Use [Conventional Commits](https://www.conventionalcommits.org/) for commits and PR titles. Use the PR title as the squash commit subject. `feat` increments the minor version, `fix` and `perf` increment the patch, and `!` in the subject or a `BREAKING CHANGE:` footer increments the major. Docs, tests, build, maintenance, and revert commits without a breaking change do not trigger a release. GitHub Releases is the changelog.

## Tooling and local commands

| File | Purpose |
| --- | --- |
| [`mise.toml`](../mise.toml) | Tool versions. `mise.lock` records the supported tool downloads. |
| [`package.json`](../package.json) | Node release tools and the `commitlint` rules for commits and PR titles. `package-lock.json` locks the dependency tree. |
| [`release.config.mjs`](../release.config.mjs) | Release rules and plugin selection for preview, JitPack-only, and Maven Central runs. |
| [`renovate.json5`](../renovate.json5) | Dependency update rules used by Renovate on the default branch. |

Install [mise](https://mise.jdx.dev/getting-started.html) and run the commands from the repository root.

```sh
mise trust
mise install --locked
mise exec -- just release-policy
mise exec -- just release-dry-run
```

CI and local commands share the recipes in [`.just/release/mod.just`](../.just/release/mod.just).
`npm test` and `npm run release:dry-run` also call those recipes and require Just on `PATH`.
[`scripts/release.mjs`](../scripts/release.mjs) selects the publisher.
[`scripts/central-publication-client.mjs`](../scripts/central-publication-client.mjs) handles Portal
and Gradle operations. [The consumer helper](../scripts/verify-consumer.mjs) is shared by Maven
Central and JitPack verification.

## Configure your repository

Set the Actions variable `RELEASE_ENABLED=true` once **CI gate** is required on `main` and the GitHub Actions release token can create version tags and GitHub Releases. Attach the last already-published `vX.Y.Z` baseline tag to its original commit when migrating an existing library. A new library starts at `v1.0.0` on its first release-worthy history. Preview the decision before turning on publication.

Maven Central is the default release channel. Set `JITPACK_ENABLED=true` for both channels, or combine it with `MAVEN_CENTRAL_ENABLED=false` for JitPack only. A JitPack-only repository can skip the Maven Central setup below.
When migrating an existing Central publisher, resolve any outstanding upload for the next version before enabling this job.

## Maven Central setup

1. Set the Maven namespace and POM metadata in `gradle.properties`, including `group`, `pomUrl`, `pomDeveloperId`, and `pomDeveloperName`. The artifact ID is the library project name. Claim the namespace in [Central Portal](https://central.sonatype.org/publish/requirements/).
2. Create a GitHub environment named `maven-central` and restrict deployment branches to protected `main`. Set these environment secrets:

   | Secret | Value |
   | --- | --- |
   | `MAVEN_CENTRAL_USERNAME` | Central Portal user token username |
   | `MAVEN_CENTRAL_PASSWORD` | Central Portal user token password |
   | `MAVEN_SIGNING_KEY` | ASCII-armored private signing key |
   | `MAVEN_SIGNING_PASSWORD` | Signing key passphrase |

   Generate the [Central Portal token](https://central.sonatype.org/publish/generate-portal-token/) and [prepare the signing key](https://central.sonatype.org/publish/requirements/gpg/) before enabling releases.

## Preview and publish

Run `mise exec -- just release-dry-run` or manually dispatch **Semantic release** on `main`. Dry run analyzes a temporary local Git remote with no publisher plugins. It displays the proposed version and notes without writing to GitHub or Central. For development, `mise exec -- just publish` publishes an unsigned snapshot to Maven Local.

Publication starts on a push to `main` after that commit's CI gate passes. Releases run one at a time without cancelling an active publication. Maven credentials are scoped to the `maven-central` environment and passed only to the Maven publisher.

When Maven Central is enabled, Vanniktech signs the artifacts and uploads one user-managed Central deployment for the version. The release job checks that the staged POM carries the verified commit SHA as its SCM tag. Once validation succeeds, semantic-release creates the Git tag. The publisher promotes the validated deployment, waits for Central to publish it, and runs the separate consumer build against public Maven Central. The JVM fixture runs a smoke test. The Android profile also compiles an Android consumer. The GitHub Release is created after the consumer passes.

## JitPack dependencies

JitPack builds the checked-in Gradle Wrapper on demand from the immutable `vX.Y.Z` tag. For this repository, use:

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google() // Needed by Android consumers.
        maven("https://jitpack.io") {
            content { includeGroup("com.github.gazon1.gradle-kotlin-kmp-library-template") }
        }
    }
}
```

```kotlin
implementation("com.github.gazon1.gradle-kotlin-kmp-library-template:lib:vX.Y.Z")
```

Substitute the owner and repository name of your library and use the tag with its leading `v`. Both profiles expose `lib` as the dependency. Gradle Module Metadata redirects JVM consumers to `lib-jvm` and, in the Android + JVM profile, Android consumers to the `lib-android` AAR. The examples, build logic, and consumer fixtures have no publication. See [JitPack's multi-module documentation](https://docs.jitpack.io/building/#multi-module-projects).

JitPack infers a compatible JDK from the Gradle Wrapper. The install command works with JDK 17, while local and GitHub Actions checks continue to use the JDK pinned in `mise.toml`. The Android profile requires the platform and build tools pinned by `android-compile-sdk` and `android-build-tools`. JitPack provides `ANDROID_HOME`, and Gradle can install missing SDK packages when their licenses are accepted. JitPack supplies the group and exact tag version to the standard Wrapper build, which installs the `:lib` publications through `publishToMavenLocal`. See the [JitPack build environment](https://docs.jitpack.io/building/#build-environment).

When JitPack is enabled, release verification checks out the tag emitted by semantic-release and waits for JitPack to report the same tag and commit. It then compiles and runs the isolated JVM smoke test and, for the Android + JVM profile, compiles a consumer against the published Android variant. Only JitPack can supply the library's coordinates. Maven Central and Google remain available for third-party dependencies. The verification job uses read-only GitHub access and no publication credentials.

To repeat the verification, manually run **Verify a published release** with the exact tag. Locally, run from a checkout of that tag:

```sh
git switch --detach vX.Y.Z
JITPACK_VERSION=vX.Y.Z mise exec -- just verify-jitpack
```

The command creates a fresh consumer project and runs Gradle with `--refresh-dependencies`. It needs the same Android SDK as CI for the Android profile. The JitPack repository page lists the build results. For this template, check the [JitPack project page](https://jitpack.io/#gazon1/gradle-kotlin-kmp-library-template), the status at `https://jitpack.io/api/builds/com.github.gazon1/gradle-kotlin-kmp-library-template/vX.Y.Z`, and the log at `https://jitpack.io/com/github/gazon1/gradle-kotlin-kmp-library-template/vX.Y.Z/build.log`.

For a timeout or rate limit, re-run the failed verification job or dispatch the read-only workflow for the same tag. A failed build status points to the JitPack log. A successful build with failed Gradle resolution calls for inspecting the module metadata, redirects, and variant dependencies. Fix a defective build or artifact in a new release. Keep previously published tags at their original commits.

## Recover an interrupted release

If semantic-release pushed the tag but GitHub Release creation failed, use the generated
notes from the original job summary to create the missing GitHub Release against the
existing tag. Use `gh release create --verify-tag` to guard against creating a new tag.
Re-run the original job so it can confirm the existing release. For a JitPack verification
failure after the release is created, use the read-only retry above.

### Recover Maven Central publication

Re-run the failed job on the original CI push. Recovery checks the deployment name, Maven coordinates,
and SCM commit. Multiple matches, a mismatched POM, or a failed deployment require operator review.

- **Before the tag exists:** The release job creates a `central-upload/` branch before uploading. Its
  name identifies the Maven coordinates and it points to the release commit. Keep this branch while
  the upload outcome is uncertain. Reruns and new release jobs for these coordinates poll for the
  existing deployment while the branch exists, even when the Portal search is empty. If polling
  times out, inspect Central Portal and contact Sonatype Support if necessary. Once Central confirms
  that no upload was accepted, or after you have resolved and dropped a terminal failed deployment,
  delete the exact `central-upload/` branch shown in the job log. A fresh gated push can then stage
  the artifacts. If a newer commit superseded the original one, confirm the old deployment is
  unpublished and untagged before dropping it and deleting the branch.
- **After the tag exists:** The rerun waits for promotion of the existing deployment and
  re-verifies published artifacts from Central, even if `main` has advanced. If the deployment
  stays `VALIDATED`, its previous promotion request may still be in flight. Confirm the outcome
  in the Portal or with Sonatype Support. If Central confirms that no promotion was accepted,
  verify the deployment ID, coordinates and SCM commit, promote that same validated deployment
  in the Portal, then re-run the job. Fix a published artifact defect with a new release.
