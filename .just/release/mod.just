set working-directory := '../..'

[doc('Install the locked Node tools and run the release policy tests')]
policy:
    npm ci --ignore-scripts
    npm test

[doc('Preview the version and notes for the next release')]
dry-run:
    npm ci --ignore-scripts
    npm run release:dry-run

[doc('Verify a published JitPack tag supplied in JITPACK_VERSION')]
verify-jitpack:
    node scripts/verify-jitpack.mjs
