const preset = 'conventionalcommits';

export function releaseConfiguration({ preview = false, mavenCentral = true } = {}) {
  return {
    branches: ['main'],
    tagFormat: 'v${version}',
    plugins: [
      ['@semantic-release/commit-analyzer', {
        preset,
        releaseRules: [
          { breaking: true, release: 'major' },
          { revert: true, release: false },
          { type: 'revert', release: false },
          { type: 'feat', release: 'minor' },
          { type: 'fix', release: 'patch' },
          { type: 'perf', release: 'patch' },
        ],
      }],
      ['@semantic-release/release-notes-generator', { preset }],
      ...(!preview ? ['./scripts/release-notes.mjs'] : []),
      ...(!preview && mavenCentral ? ['./scripts/central-release.mjs'] : []),
      ...(!preview ? [
        ['@semantic-release/github', {
          successCommentCondition: false,
          failCommentCondition: false,
          releasedLabels: false,
        }],
      ] : []),
    ],
  };
}

export default releaseConfiguration();
