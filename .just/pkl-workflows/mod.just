set working-directory := '../..'

[doc('Generate the GitHub Actions workflows from Pkl')]
generate:
    pkl eval --multiple-file-output-path .github/workflows .github/pkl/workflows.pkl

[doc('Test CI gate outcomes and Kotlin lint behavior')]
test:
    node --test .github/scripts/*.test.mjs

[doc('Check workflow drift and validate the generated YAML')]
check: test
    sh .github/scripts/check-workflows.sh
    actionlint .github/workflows/*.yml
    yamllint -c .github/yamllint.yml .github/workflows/*.yml .github/pkl/actions.lock.yml
