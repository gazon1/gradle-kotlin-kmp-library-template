import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';

const event = JSON.parse(readFileSync(process.env.GITHUB_EVENT_PATH, 'utf8'));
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
    for (const sha of commits.trim().split('\n').filter(Boolean)) lintCommit(sha);
    break;
  }
  case 'push':
    if (/^0+$/.test(event.before)) lintCommit(event.after);
    else commitlint(['--from', event.before, '--to', event.after]);
    break;
}
