import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';

const event = JSON.parse(readFileSync(process.env.GITHUB_EVENT_PATH, 'utf8'));
const commitlint = (args, input) =>
  execFileSync('node_modules/.bin/commitlint', args, { input, stdio: ['pipe', 'inherit', 'inherit'] });
const lintCommit = (sha) => commitlint([], execFileSync('git', ['show', '-s', '--format=%B', sha]));

switch (process.env.GITHUB_EVENT_NAME) {
  case 'pull_request':
    commitlint([], `${event.pull_request.title}\n`);
    commitlint(['--from', event.pull_request.base.sha, '--to', event.pull_request.head.sha]);
    break;
  case 'push':
    if (/^0+$/.test(event.before)) lintCommit(event.after);
    else commitlint(['--from', event.before, '--to', event.after]);
    break;
}
