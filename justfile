mod gradle '.just/gradle'
mod tests '.just/tests'
mod pkl-workflows '.just/pkl-workflows'
mod release '.just/release'

[doc('List commands and modules')]
default:
    @"{{ just_executable() }}" --list --list-submodules

[doc('Install the pinned tools and Node dependencies')]
setup:
    mise install
    mise exec -- "{{ just_executable() }}" release::install

alias help := default
alias agent-check := agent_check
alias build := gradle::build
alias android := gradle::android
alias android-sdk := gradle::android-sdk
alias android-fixture := gradle::android-fixture
alias android-apksim := gradle::android-apksim
alias api := gradle::api
alias consumer := gradle::consumer
alias matrix := gradle::matrix
alias docs := gradle::docs
alias apidocs := gradle::docs
alias publish := gradle::publish
alias clean := gradle::clean

alias test := tests::jvm
alias lint := tests::lint
alias format := tests::format
alias detekt := tests::detekt
alias coverage := tests::coverage

alias workflows := pkl-workflows::generate
alias workflows-test := pkl-workflows::test
alias workflows-check := pkl-workflows::check

alias release-policy := release::policy
alias release-dry-run := release::dry-run
alias verify-jitpack := release::verify-jitpack

[doc('Check local agent build prerequisites without installing or changing tools')]
agent_check:
    #!/usr/bin/env bash
    set -euo pipefail
    command -v mise >/dev/null || { echo 'mise is missing. Install mise, then retry.' >&2; exit 127; }
    command -v just >/dev/null || { echo 'just is missing. Run mise trust and mise install.' >&2; exit 127; }
    command -v python3 >/dev/null || { echo 'python3 is required by ./gw for Gradle home setup.' >&2; exit 127; }
    test -x ./gw || { echo './gw is missing or not executable.' >&2; exit 1; }
    mise trust --show
    test -s mise.lock || { echo 'mise.lock is missing. Review mise.toml and run mise lock.' >&2; exit 1; }
    mise lock --dry-run --quiet >/dev/null
    mise which java >/dev/null || { echo 'The pinned JDK is not installed. Run mise install --locked.' >&2; exit 1; }
    mise which heavy >/dev/null || { echo 'heavy is not installed. Review mise.toml, then run mise install --locked.' >&2; exit 1; }
    java -version
    heavy --version
    heavy --status

[doc('Launch Codex with this worktree’s mise environment')]
agent:
    mise exec -- codex
