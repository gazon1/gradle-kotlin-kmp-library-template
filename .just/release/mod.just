set working-directory := '../..'
set positional-arguments

[doc('Install the locked Node tools and run the release policy tests')]
policy: install test

[doc('Install the locked Node release tools')]
install:
    npm ci --ignore-scripts

[doc('Run release policy tests with the installed Node tools')]
test *options:
    node --test --test-isolation=none scripts/*.test.mjs "$@"

[doc('Preview the version and notes for the next release')]
dry-run: install preview

[doc('Preview a release with the installed Node tools')]
preview *options:
    node scripts/release-dry-run.mjs "$@"

[doc('Check commit history from the GitHub Actions event')]
lint-commits:
    node scripts/lint-commits.mjs

[doc('Run publication for a verified main-branch CI build')]
publish:
    node scripts/release.mjs

[doc('Verify a published JitPack tag supplied in JITPACK_VERSION')]
verify-jitpack:
    node scripts/verify-jitpack.mjs
