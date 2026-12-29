<!-- Basic guidelines, should be refined -->

# Contributing Guidelines

One can contribute to the project by reporting issues or submitting changes via pull request.

## Reporting issues

Please use [GitHub issues](https://github.com/gazon1/gradle-kotlin-kmp-library-template/issues) for filing feature requests and bug reports.

## Submitting changes

Submit pull requests [here](https://github.com/gazon1/gradle-kotlin-kmp-library-template/pulls).
However, please keep in mind that maintainers will have to support the resulting code of the project,
so do familiarize yourself with the following guidelines.

<!-- TODO: discuss git flow -->
<!-- TODO: align coding conventions with what the team is actually using -->

* If you make any code changes:
    * Follow the [Kotlin Coding Conventions](https://kotlinlang.org/docs/reference/coding-conventions.html).
        * Use 4 spaces for indentation.
        * Do not use imports with '*'.
    * [Build the project](#building) to make sure it all works and passes the tests.
* If you fix a bug:
    * Write the test that reproduces the bug.
    * Fixes without tests are accepted only in exceptional circumstances if it can be shown that writing the
      corresponding test is too hard or otherwise impractical.
      * Follow the style of writing tests that is used in this project:
        name test functions as
        ```kotlin
          fun `should do something`() = runTest {...}
        ```                                          
      * Use [kotest assertions](https://kotest.io/docs/assertions/assertions.html)

* Comment on the existing issue if you want to work on it. Ensure that the issue not only describes a problem but also describes a solution that has received positive feedback. Propose a solution if none has been suggested.

## Documentation

The API documentation is published to GitHub Pages by the **Publish Documentation** workflow on
every push to `main`. The guides in `docs/` are the source of truth for the template contract:
the [bootstrap guide](docs/bootstrap.md), the [support matrix](docs/support-matrix.md), and the
[maintenance contract](docs/maintenance.md).

## Building

Use the `justfile` to run common Gradle and CI tasks.

Review and trust the project with [mise](https://mise.jdx.dev/getting-started.html), then run
`mise install`. In each new worktree, review and trust its `mise.toml` when prompted;
mise resolves the wrapper path from that worktree's config root. Run `just agent` to start Codex
with the mise environment, or `mise exec -- codex` directly. Codex and its child processes inherit
mise's PATH and environment. Run `just agent-check` to inspect prerequisites without installing tools.
See [the local command table](README.md#local-commands-and-ci) for the same checks CI runs.

Run `gradle :lib:check` in a mise-activated shell (or `mise exec -- gradle :lib:check`) to verify
only the library. Run `just format` for ktlint formatting and `just detekt` for semantic analysis.
Use Conventional Commit messages and PR titles so semantic-release can calculate versions and notes.

Use ordinary `gradle` from mise or a `just` recipe for local builds. The mise command wrapper
routes it through `gw`, which provides a worktree-private Gradle User Home and Heavy admission
control. A Gradle command outside mise is not guaranteed to use `gw`; `./gradlew` is separate and
is not intercepted. IDE Gradle Sync can bypass this policy; configure the IDE to use `gw` when
supported.
