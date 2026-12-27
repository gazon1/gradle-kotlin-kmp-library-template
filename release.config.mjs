export default {
  branches: ['main'],
  tagFormat: 'v${version}',
  plugins: [
    '@semantic-release/commit-analyzer',
    '@semantic-release/release-notes-generator',
    './scripts/central-release.mjs',
    ['@semantic-release/github', { successCommentCondition: false, failCommentCondition: false, releasedLabels: false }],
  ],
};
