set working-directory := '../..'

[doc('Generate the GitHub Actions workflows from Pkl')]
generate $directory=".github/workflows":
    pkl eval --multiple-file-output-path "$directory" .github/pkl/workflows.pkl

[doc('Test CI gate outcomes and Kotlin lint behavior')]
test:
    node --test .github/scripts/*.test.mjs

[doc('Check workflow drift, the publication policy, and the generated YAML')]
check: test _check-drift
    actionlint .github/workflows/*.yml
    yamllint -c .github/yamllint.yml .github/workflows/*.yml .github/pkl/actions.lock.yml

[private]
_check-drift:
    scripts/check-workflow-drift.sh
