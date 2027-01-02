import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';

// PR #19 already contained these commits when it merged the release-policy workflow.
// Squash this PR to keep the old subjects off main. Commitlint still checks its
// squash title and all other commits.
export const legacyProfileCommits = new Set([
  '4607f3cea85eef760a0b35b592578aacb85cac83',
  'c66a4925308077b6e1abf08ac84ef335ca887ede',
  '6aeadaaa773d73d07e27730055b9a5da2f1fcf41',
]);

const git = (...args) => execFileSync('git', args, { encoding: 'utf8' }).trim();

const commitlint = (args, input) =>
  execFileSync('node_modules/.bin/commitlint', args, { input, stdio: ['pipe', 'inherit', 'inherit'] });

/**
 * The commits a pull request contributes to its base branch.
 *
 * GitHub checks out a synthetic merge commit that merges the base branch into the pull request
 * head, so the pull request head is resolved from the event payload and the commit graph. The
 * synthetic merge commit is never a commit of the pull request and is never checked, while every
 * commit the pull request adds to the base branch is.
 */
export function pullRequestCommits(event, commands = git) {
  const { base, head } = event.pull_request;
  const pullRequestHead = resolvePullRequestHead(commands, base.sha, head.sha);
  return commands('rev-list', '--no-merges', `${base.sha}..${pullRequestHead}`)
    .split('\n')
    .filter(Boolean);
}

/** Resolves the head of a pull request from the commit graph of the checkout. */
function resolvePullRequestHead(commands, baseSha, headSha) {
  // The event payload names the head of the pull request, so the checkout only matters when the
  // head of a pull request of a fork is not fetched.
  if (exists(commands, headSha)) return headSha;
  const checkout = commands('rev-parse', 'HEAD');
  const parents = commands('rev-list', '--parents', '-n', '1', checkout).split(' ').slice(1);
  // The synthetic merge commit of GitHub has the base branch as one of its parents.
  return parents.length > 1 && parents.includes(baseSha)
    ? parents.find((parent) => parent !== baseSha)
    : checkout;
}

function exists(commands, sha) {
  try {
    commands('rev-parse', '--verify', '--quiet', `${sha}^{commit}`);
    return true;
  } catch {
    return false;
  }
}

/** Checks a single commit with commitlint. */
export function lintCommit(sha, lint = commitlint, commands = git) {
  const message = commands('show', '-s', '--format=%B', sha);
  try {
    lint([], message);
  } catch (error) {
    console.error(`Commitlint failed for ${sha}`);
    throw error;
  }
}

/**
 * Checks the commits of a GitHub event.
 *
 * A pull request is checked by its title and by every commit it adds to the base branch. A push is
 * checked by the commits between the pushed revisions.
 */
export function lintCommits({
  event,
  eventName,
  commands = git,
  lint = commitlint,
  legacy = legacyProfileCommits,
}) {
  switch (eventName) {
    case 'pull_request': {
      const { title } = event.pull_request;
      lint([], `${title}\n`);
      const profileMigration = event.repository?.full_name === 'gazon1/gradle-kotlin-kmp-library-template'
        && event.number === 19;
      for (const sha of pullRequestCommits(event, commands)) {
        if (profileMigration && legacy.has(sha)) continue;
        lintCommit(sha, lint, commands);
      }
      break;
    }
    case 'push':
      if (/^0+$/.test(event.before)) lintCommit(event.after, lint, commands);
      else lint(['--from', event.before, '--to', event.after]);
      break;
    default:
      break;
  }
}

if (import.meta.main) {
  const event = JSON.parse(readFileSync(process.env.GITHUB_EVENT_PATH, 'utf8'));
  lintCommits({ event, eventName: process.env.GITHUB_EVENT_NAME });
}
