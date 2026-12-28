import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';

const event = JSON.parse(readFileSync(process.env.GITHUB_EVENT_PATH, 'utf8'));

// PR #19 already contained these commits when it merged the release-policy workflow.
// Squash this PR to keep the old subjects off main. Commitlint still checks its
// squash title and all other commits.
const legacyProfileCommits = new Set([
  '4607f3cea85eef760a0b35b592578aacb85cac83',
  'c66a4925308077b6e1abf08ac84ef335ca887ede',
  '6aeadaaa773d73d07e27730055b9a5da2f1fcf41',
]);

const commitlint = (args, input) =>
  execFileSync('node_modules/.bin/commitlint', args, { input, stdio: ['pipe', 'inherit', 'inherit'] });
const lintCommit = (sha) => {
  const message = execFileSync('git', ['show', '-s', '--format=%B', sha]);
  try {
    commitlint([], message);
  } catch (error) {
    console.error(`Commitlint failed for ${sha}`);
    throw error;
  }
};

switch (process.env.GITHUB_EVENT_NAME) {
  case 'pull_request': {
    const { title, base, head } = event.pull_request;
    commitlint([], `${title}\n`);
    const commits = execFileSync('git', ['rev-list', '--no-merges', `${base.sha}..${head.sha}`, '--'], {
      encoding: 'utf8',
    });
    const profileMigration = event.repository?.full_name === 'gazon1/gradle-kotlin-kmp-library-template'
      && event.number === 19;
    for (const sha of commits.trim().split('\n').filter(Boolean)) {
      if (profileMigration && legacyProfileCommits.has(sha)) continue;
      lintCommit(sha);
    }
    break;
  }
  case 'push':
    if (/^0+$/.test(event.before)) lintCommit(event.after);
    else commitlint(['--from', event.before, '--to', event.after]);
    break;
}
