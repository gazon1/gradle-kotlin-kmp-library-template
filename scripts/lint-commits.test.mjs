import assert from 'node:assert/strict';
import { execFileSync, spawnSync } from 'node:child_process';
import { copyFileSync, mkdtempSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { lintCommits, pullRequestCommits } from './lint-commits.mjs';

const environment = { PATH: process.env.PATH, GIT_CONFIG_GLOBAL: '/dev/null', GIT_CONFIG_NOSYSTEM: '1' };

/** Creates a repository with a base branch, a pull request branch and a synthetic merge commit. */
const repository = () => {
  const directory = mkdtempSync(join(tmpdir(), 'lint-commit-history-'));
  const git = (...args) => execFileSync('git', args, { cwd: directory, env: environment, encoding: 'utf8' }).trim();
  git('init', '-q', '--initial-branch=main');
  git('config', 'user.name', 'Commit Lint');
  git('config', 'user.email', 'lint@example.test');
  const commit = (subject) => {
    git('commit', '-q', '--allow-empty', '-m', subject);
    return git('rev-parse', 'HEAD');
  };
  const root = commit('chore: establish the history');
  git('switch', '-q', '-c', 'topic');
  const first = commit('feat: add a calculation');
  const second = commit('fix: handle an empty input');
  git('switch', '-q', '-c', 'side', first);
  const side = commit('test: cover the new calculation');
  git('switch', '-q', 'topic');
  git('merge', '-q', '--no-ff', '-m', '.', 'side');
  const merged = git('rev-parse', 'HEAD');
  git('switch', '-q', '-c', 'invalid-side', first);
  const invalid = commit('.');
  const afterInvalid = commit('fix: correct the rounding');
  git('switch', '-q', 'topic');
  git('merge', '-q', '--no-ff', '-m', 'Merge branch invalid-side', 'invalid-side');
  const mergedWithInvalidCommit = git('rev-parse', 'HEAD');
  git('switch', '-q', 'main');
  const updatedBase = commit('legacy commit already on main');
  git('switch', '-q', '-c', 'pull-request', second);
  git('merge', '-q', '--no-ff', '-m', 'Merge pull request #47 from gazon1/topic', 'main');
  const syntheticMerge = git('rev-parse', 'HEAD');
  git('switch', '-q', 'topic');
  return {
    directory,
    git,
    root,
    first,
    second,
    side,
    invalid,
    afterInvalid,
    merged,
    mergedWithInvalidCommit,
    syntheticMerge,
    updatedBase,
  };
};

test('the commits of a pull request are the commits it adds to the base branch', () => {
  const repo = repository();
  try {
    const event = { pull_request: { base: { sha: repo.updatedBase }, head: { sha: repo.second } } };
    const commits = pullRequestCommits(event, repo.git);

    assert.deepEqual([...commits].sort(), [repo.first, repo.second].sort());
    assert.ok(!commits.includes(repo.merged), 'The merge commit is not a commit of the pull request');
  } finally {
    rmSync(repo.directory, { recursive: true, force: true });
  }
});

test('a pull request that reports the synthetic merge commit checks the pull request head', () => {
  const repo = repository();
  try {
    const event = { pull_request: { base: { sha: repo.updatedBase }, head: { sha: repo.merged } } };
    const commits = pullRequestCommits(event, repo.git);

    assert.ok(!commits.includes(repo.merged), 'The synthetic merge commit is never checked');
    assert.deepEqual([...commits].sort(), [repo.first, repo.second, repo.side].sort());
  } finally {
    rmSync(repo.directory, { recursive: true, force: true });
  }
});

test('a pull request checks its title and every commit of the pull request', () => {
  const repo = repository();
  try {
    const checked = [];
    const lint = (args, input) => checked.push(input.trim());

    lintCommits({
      event: { pull_request: { title: 'feat: add calculations', base: { sha: repo.updatedBase }, head: { sha: repo.second } } },
      eventName: 'pull_request',
      commands: repo.git,
      lint,
    });

    assert.deepEqual(checked, ['feat: add calculations', 'fix: handle an empty input', 'feat: add a calculation']);
  } finally {
    rmSync(repo.directory, { recursive: true, force: true });
  }
});

test('the synthetic merge commit of a pull request checkout is not checked', () => {
  const repo = repository();
  try {
    repo.git('checkout', '-q', repo.merged);
    const checked = [];
    const lint = (args, input) => checked.push(input.trim());

    lintCommits({
      event: { pull_request: { title: 'feat: add calculations', base: { sha: repo.updatedBase }, head: { sha: repo.second } } },
      eventName: 'pull_request',
      commands: repo.git,
      lint,
    });

    assert.ok(!checked.includes('.'), 'The synthetic merge commit is not passed to commitlint');
    assert.deepEqual(checked, ['feat: add calculations', 'fix: handle an empty input', 'feat: add a calculation']);
  } finally {
    rmSync(repo.directory, { recursive: true, force: true });
  }
});

test('a pull request whose head is not fetched checks the head of the merge commit', () => {
  const repo = repository();
  try {
    repo.git('checkout', '-q', repo.syntheticMerge);
    const checked = [];
    const lint = (args, input) => checked.push(input.trim());

    lintCommits({
      event: {
        pull_request: {
          title: 'feat: add calculations',
          base: { sha: repo.updatedBase },
          head: { sha: '0'.repeat(40) },
        },
      },
      eventName: 'pull_request',
      commands: repo.git,
      lint,
    });

    assert.ok(!checked.includes('Merge pull request #47 from gazon1/topic'), 'The merge commit is not checked');
    assert.deepEqual(checked, ['feat: add calculations', 'fix: handle an empty input', 'feat: add a calculation']);
  } finally {
    rmSync(repo.directory, { recursive: true, force: true });
  }
});

test('a commit of a pull request that is brought in by a merge is checked', () => {
  const repo = repository();
  try {
    const checked = [];
    const lint = (args, input) => checked.push(input.trim());

    lintCommits({
      event: { pull_request: { title: 'feat: add calculations', base: { sha: repo.updatedBase }, head: { sha: repo.mergedWithInvalidCommit } } },
      eventName: 'pull_request',
      commands: repo.git,
      lint,
    });

    assert.ok(checked.includes('.'), 'The invalid commit of the merged branch is checked');
  } finally {
    rmSync(repo.directory, { recursive: true, force: true });
  }
});

test('the legacy commits are exempt only in the migration pull request', () => {
  const repo = repository();
  try {
    const legacy = new Set([repo.invalid]);
    const checked = [];
    const lint = (args, input) => checked.push(input.trim());
    const event = {
      number: 19,
      repository: { full_name: 'gazon1/gradle-kotlin-kmp-library-template' },
      pull_request: { title: 'feat: add calculations', base: { sha: repo.updatedBase }, head: { sha: repo.invalid } },
    };

    lintCommits({ event, eventName: 'pull_request', commands: repo.git, lint, legacy });
    assert.ok(!checked.includes('.'), 'The legacy commit of the migration pull request is exempt');

    checked.length = 0;
    lintCommits({
      event: { ...event, number: 47 },
      eventName: 'pull_request',
      commands: repo.git,
      lint,
      legacy,
    });
    assert.ok(checked.includes('.'), 'The legacy commit is checked in every other pull request');
  } finally {
    rmSync(repo.directory, { recursive: true, force: true });
  }
});

test('the command checks GitHub pull request and push histories', async (t) => {
  const repo = repository();
  const directory = repo.directory;
  try {
    copyFileSync(new URL('../package.json', import.meta.url), join(directory, 'package.json'));
    symlinkSync(new URL('../node_modules/', import.meta.url), join(directory, 'node_modules'), 'dir');

    const lint = (event, payload, expected) => {
      const eventPath = join(directory, 'event.json');
      writeFileSync(eventPath, JSON.stringify(payload));
      const script = fileURLToPath(new URL('./lint-commits.mjs', import.meta.url));
      const result = spawnSync(process.execPath, [script], {
        cwd: directory, encoding: 'utf8', timeout: 10_000,
        env: { ...environment, GITHUB_EVENT_NAME: event, GITHUB_EVENT_PATH: eventPath },
      });
      assert.equal(result.status, expected, result.error?.message ?? result.stdout + result.stderr);
      if (expected !== 0) assert.match(result.stdout, /\[type-empty\]/);
    };
    const pr = (head, title = 'feat: add calculations') => ({
      pull_request: { title, base: { sha: repo.updatedBase }, head: { sha: head } },
    });

    for (const [label, head, title, expected] of [
      ['one PR commit with a scoped title', repo.first, 'feat(api): add a public function', 0],
      ['multiple PR commits with a breaking title', repo.second, 'fix!: remove the obsolete overload', 0],
      ['PR merge with an arbitrary merge message', repo.merged, undefined, 0],
      ['invalid ordinary PR commit', repo.invalid, undefined, 1],
      ['invalid ordinary commit brought in by a PR merge', repo.mergedWithInvalidCommit, undefined, 1],
      ['invalid PR title', repo.second, '.', 1],
    ]) {
      await t.test(label, () => lint('pull_request', pr(head, title), expected));
    }
    await t.test('a new invalid commit is rejected in the profile migration PR', () => {
      lint('pull_request', {
        ...pr(repo.invalid),
        number: 19,
        repository: { full_name: 'gazon1/gradle-kotlin-kmp-library-template' },
      }, 1);
    });
    for (const [label, before, after, expected] of [
      ['correct push range', repo.root, repo.second, 0],
      ['push excludes the before commit', repo.invalid, repo.afterInvalid, 0],
      ['invalid ordinary commit in a push range', repo.first, repo.invalid, 1],
      ['first push with a correct commit', '0'.repeat(40), repo.root, 0],
      ['first push with an invalid commit', '0'.repeat(40), repo.invalid, 1],
    ]) {
      await t.test(label, () => lint('push', { before, after }, expected));
    }
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
});
