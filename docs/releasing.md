# Release to Maven Central

Semantic-release owns the version, `v${version}` tag, and generated notes. Maven publication uses that version instead of the development snapshot in `gradle.properties`. Use Conventional Commits for commits and PR titles. Use the PR title as the squash commit subject. `feat` increments the minor version, `fix` and `perf` increment the patch, and a breaking change increments the major. Docs, tests, build, and maintenance commits ordinarily do not trigger a release. GitHub Releases is the changelog.

## Configure your repository

1. Set the Maven namespace and POM metadata in `gradle.properties`, including `group`, `pomUrl`, `pomDeveloperId`, and `pomDeveloperName`. The artifact ID is the library project name. Claim the namespace in [Central Portal](https://central.sonatype.org/publish/requirements/).
2. Create a GitHub environment named `maven-central` and restrict deployment branches to protected `main`. Set these environment secrets:

   | Secret | Value |
   | --- | --- |
   | `MAVEN_CENTRAL_USERNAME` | Central Portal user token username |
   | `MAVEN_CENTRAL_PASSWORD` | Central Portal user token password |
   | `MAVEN_SIGNING_KEY` | ASCII-armored private signing key |
   | `MAVEN_SIGNING_PASSWORD` | Signing key passphrase |

   Generate the [Central Portal token](https://central.sonatype.org/publish/generate-portal-token/) and [prepare the signing key](https://central.sonatype.org/publish/requirements/gpg/) before enabling releases.
3. Require **CI gate** on `main` and allow the GitHub Actions release token to create version tags and GitHub releases. For an existing library, make its last already-published `vX.Y.Z` tag reachable from `main`, at the commit that produced it. For a new library, semantic-release selects its initial version from the history. Preview the result before turning on publication.
4. Set the repository Actions variable `RELEASE_ENABLED` to `true`. The release job starts on a push to `main` after that commit's CI gate passes. Publication runs one at a time, without cancelling an active job. Release secrets are scoped to the publication environment and are never used by PR, dry-run, or build jobs.

## Preview and publish

Run `mise exec -- make release-dry-run` or manually dispatch **Semantic release** on `main`. Dry run analyzes a temporary local Git remote with no publisher plugins. It displays the proposed version and notes without writing to GitHub or Central. For development, `mise exec -- make publish` publishes an unsigned snapshot to Maven Local.

On a release push, Vanniktech signs the artifacts and uploads one user-managed Central deployment for the version. The release job checks that the staged POM carries the verified commit SHA as its SCM tag. Once validation succeeds, semantic-release creates the Git tag. The publisher promotes the validated deployment, waits for Central to publish it, and runs the separate consumer build against public Maven Central. The JVM fixture runs a smoke test. The Android profile also compiles an Android consumer. The GitHub Release is created after the consumer passes.

## Recover an interrupted release

Re-run the failed release job on the original CI push. The deployment name derives from the Maven coordinates, and the POM records the producing commit. A retry checks both before promotion. It reuses a validated or published deployment and stops if more than one deployment matches, if the staged POM belongs to another commit, or if Central reports a failed deployment.

- **Before Central validates:** Inspect the deployment and its validation messages. If Central shows a failed, unpublished deployment, resolve the cause and remove that failed deployment in the Portal before retrying. If the upload response was lost, confirm its state in the Portal before removing anything.
- **Before the Git tag exists:** Re-run the original push while it is still the head of `main`. If a newer commit superseded it, confirm that the old deployment is unpublished and untagged, drop it, and let the newer gated push stage its own artifacts.
- **After the Git tag exists:** Re-run the original push even if `main` has advanced. Recovery resumes only the existing deployment for that tag and commit. If consumer resolution failed because of propagation, the retry verifies from Central again. If verification discovers an artifact defect after publication, fix it through a new Conventional Commit and release.
- **After Maven succeeds but GitHub Releases fails:** Use the existing tag and the notes recorded in the original job summary to create the missing GitHub Release. Re-run the original job to confirm the published artifacts and GitHub Release. Keep the tag and the Maven coordinates intact.

The release policy tests use temporary Git repositories and simulated Central deployment states. They cover an interrupted upload, interrupted promotion, consumer retry, and a deployment from the wrong commit.
