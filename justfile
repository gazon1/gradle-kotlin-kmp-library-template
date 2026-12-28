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
