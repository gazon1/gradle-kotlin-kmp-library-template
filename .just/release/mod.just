set working-directory := '../..'

[doc('Install the locked Node tools and run the release policy tests')]
policy: install
    npm test

[doc('Install the locked Node release tools')]
install:
    npm ci --ignore-scripts

[doc('Preview the version and notes for the next release')]
dry-run: install
    npm run release:dry-run

[doc('Verify a published JitPack tag supplied in JITPACK_VERSION')]
verify-jitpack:
    node scripts/verify-jitpack.mjs
