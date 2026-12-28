set working-directory := '../..'

[doc('Generate the GitHub Actions workflows from Pkl')]
generate $directory=".github/workflows":
    pkl eval --multiple-file-output-path "$directory" config/workflows/workflows.pkl

[doc('Test CI gate outcomes and Kotlin lint behavior')]
test:
    node --test .github/scripts/*.test.mjs

[doc('Check workflow drift and validate the generated YAML')]
check: test _check-drift
    actionlint .github/workflows/*.yml
    yamllint -c .github/yamllint.yml .github/workflows/*.yml config/workflows/actions.lock.yml

[private]
_check-drift:
    #!/bin/sh
    set -eu
    generated=$(mktemp -d)
    trap 'rm -rf "$generated"' EXIT
    "{{ just_executable() }}" pkl-workflows::generate "$generated" >/dev/null
    diff -ru .github/workflows "$generated"
