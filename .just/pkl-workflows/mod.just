set working-directory := '../..'

[doc('Generate the GitHub Actions workflows from Pkl')]
generate:
    pkl eval --multiple-file-output-path .github/workflows .github/pkl/workflows.pkl

[doc('Run workflow and quality policy tests')]
test:
    pkl test .github/pkl/tests/*.pkl
    node --test .github/scripts/*.test.mjs

[doc('Check workflow drift and validate the generated YAML')]
check: test
    sh .github/scripts/check-workflows.sh
    actionlint .github/workflows/*.yml
    yamllint -c .github/yamllint.yml .github/workflows/*.yml .github/pkl/actions.lock.yml
