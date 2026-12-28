mod gradle '.just/gradle'
mod tests '.just/tests'
mod pkl-workflows '.just/pkl-workflows'
mod release '.just/release'

[doc('Generate the selected library profile from typed Pkl configuration')]
config profile='jvm':
    pkl eval --env-var "LIBRARY_PROFILE={{profile}}" config/tools/ProfileOutput.pkl --output-path gradle/library-profile.txt

[doc('Check typed configuration defaults, overrides, and workflow generation')]
config-check:
    #!/bin/sh
    set -eu
    generated=$(mktemp)
    repeated=$(mktemp)
    trap 'rm -f "$generated" "$repeated"' EXIT
    pkl eval config/tools/ProfileOutput.pkl --output-path "$generated"
    diff -u gradle/library-profile.txt "$generated"
    pkl eval config/tools/ProfileOutput.pkl --output-path "$repeated"
    diff -u "$generated" "$repeated"
    test "$(UNDECLARED_LIBRARY_PROFILE=android-jvm pkl eval config/tools/ProfileOutput.pkl)" = jvm
    test "$(pkl eval --env-var LIBRARY_PROFILE=android-jvm config/tools/ProfileOutput.pkl)" = android-jvm
    if pkl eval --env-var LIBRARY_PROFILE=invalid config/tools/ProfileOutput.pkl >/dev/null 2>&1; then
        echo 'Invalid library profile unexpectedly evaluated' >&2
        exit 1
    fi
    if pkl eval config/fixtures/InvalidLibraryProfile.pkl >/dev/null 2>&1; then
        echo 'Invalid library fixture unexpectedly evaluated' >&2
        exit 1
    fi
    just workflows-check

[doc('List commands and modules')]
default:
    @"{{ just_executable() }}" --list --list-submodules

[doc('Install the pinned tools and Node dependencies')]
setup:
    mise install
    mise exec -- "{{ just_executable() }}" release::install

alias help := default
alias build := gradle::build
alias android := gradle::android
alias android-sdk := gradle::android-sdk
alias android-fixture := gradle::android-fixture
alias android-apksim := gradle::android-apksim
alias api := gradle::api
alias consumer := gradle::consumer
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
