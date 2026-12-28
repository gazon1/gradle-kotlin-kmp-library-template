<!-- Basic guidelines, should be refined -->

# Contributing Guidelines

One can contribute to the project by reporting issues or submitting changes via pull request.

## Reporting issues

Please use [GitHub issues](https://github.com/kpavlov/gradle-kotlin-kmp-library-template/issues) for filing feature requests and bug reports.

## Submitting changes

Submit pull requests [here](https://github.com/kpavlov/gradle-kotlin-kmp-library-template/pulls).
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
          fun `Should do something`() = runTest {...}
        ```                                          
      * Use [kotest assertions](https://kotest.io/docs/assertions/assertions.html)

* Comment on the existing issue if you want to work on it. Ensure that the issue not only describes a problem but also describes a solution that has received positive feedback. Propose a solution if none has been suggested.

## Documentation

The documentation is published on ... . 

## Building

Use the `justfile` to run common Gradle and CI tasks.

Review and trust the project with [mise](https://mise.jdx.dev/getting-started.html), then run
`mise install --locked` followed by `mise exec -- just setup`. In a secondary worktree, repeat
the trust and locked install steps there. Run `just agent-check` to inspect prerequisites without
installing tools.
See [the local command table](README.md#local-commands-and-ci) for the same checks CI runs.

Run `mise exec -- ./gw :lib:check` to verify only the library. Run
`mise exec -- just format` for ktlint formatting and `mise exec -- just detekt` for semantic analysis.
Use Conventional Commit messages and PR titles so semantic-release can calculate versions and notes.

Use `./gw` or a `just` recipe for local Gradle builds. IDE Gradle Sync can bypass Heavy and the
worktree-private Gradle home; delegate IDE build actions to Gradle (Preferences -> Build,
Execution, Deployment -> Build Tools -> Gradle -> Build and run) and configure the IDE to use
`gw` when supported.
