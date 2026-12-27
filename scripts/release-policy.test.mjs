import assert from 'node:assert/strict';
import { execFileSync, spawnSync } from 'node:child_process';
import { mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import { pathToFileURL } from 'node:url';
import semanticRelease from 'semantic-release';
import { releaseConfiguration } from '../release.config.mjs';
import { publishDeployment, stageDeployment } from './central-release.mjs';
import { prepare as recordReleaseNotes } from './release-notes.mjs';

test('semantic-release calculates versions and notes without mutating local remotes', async () => {
  const cases = [
    ['feat: add calculation mode', '1.3.0'],
    ['fix: handle negative zero', '1.2.4'],
    ['perf: avoid an allocation', '1.2.4'],
    ['feat!: remove the old API\n\nBREAKING CHANGE: replace the old API', '2.0.0'],
    ['fix!: remove the old overload', '2.0.0'],
    ['refactor: replace the interface\n\nBREAKING CHANGE: the old interface has moved', '2.0.0'],
    ['feat: introduce the library', '1.0.0', null],
    ['revert: undo a previous change', false],
    ['docs: explain unit conversions', false],
    ['chore: initialize build tools', false],
  ];
  for (const [message, expected, baseline = 'v1.2.3'] of cases) {
    const directory = mkdtempSync(join(tmpdir(), 'release-policy-'));
    const repository = join(directory, 'remote.git');
    const checkout = join(directory, 'worktree');
    const git = (...args) => execFileSync('git', args, { cwd: checkout, encoding: 'utf8' }).trim();
    try {
      execFileSync('git', ['init', '-q', '--bare', '--initial-branch=main', repository]);
      execFileSync('git', ['clone', '-q', repository, checkout], { stdio: 'pipe' });
      git('config', 'user.name', 'Release Policy');
      git('config', 'user.email', 'policy@example.test');
      git('commit', '-q', '--allow-empty', '-m', 'chore: establish release baseline');
      if (baseline) git('tag', baseline);
      git('commit', '-q', '--allow-empty', '-m', message);
      git('push', '-q', 'origin', 'main', '--tags');
      const before = git('ls-remote', 'origin');
      const result = await semanticRelease({
        ...releaseConfiguration({ preview: true }),
        repositoryUrl: pathToFileURL(repository).href,
        dryRun: true,
        ci: false,
      }, { cwd: checkout, env: { PATH: process.env.PATH } });
      assert.equal(result && result.nextRelease.version, expected, message);
      if (result) {
        assert.equal(result.nextRelease.gitTag, `v${expected}`);
        assert.ok(result.nextRelease.notes.includes(message.split(': ')[1].split('\n')[0]));
      }
      assert.equal(git('ls-remote', 'origin'), before);
      assert.equal(git('status', '--porcelain'), '');
    } finally {
      rmSync(directory, { recursive: true, force: true });
    }
  }
});

test('a JitPack-only release keeps semantic-release notes available for GitHub release recovery', () => {
  const preview = releaseConfiguration({ preview: true });
  const jitpackOnly = releaseConfiguration({ mavenCentral: false });
  assert.deepEqual(jitpackOnly.plugins.slice(0, 2), preview.plugins);
  assert.ok(releaseConfiguration().plugins.includes('./scripts/central-release.mjs'));
  assert.ok(!jitpackOnly.plugins.includes('./scripts/central-release.mjs'));

  const directory = mkdtempSync(join(tmpdir(), 'release-notes-'));
  try {
    const summary = join(directory, 'summary.md');
    recordReleaseNotes({}, {
      env: { GITHUB_STEP_SUMMARY: summary },
      nextRelease: { gitTag: 'v1.2.3', notes: 'The notes calculated by semantic-release.' },
    });
    assert.equal(readFileSync(summary, 'utf8'), '## v1.2.3\n\nThe notes calculated by semantic-release.\n');
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
});

const poll = async (operation, done) => {
  const value = await operation();
  assert.ok(done(value), 'The fake Portal returns the terminal state immediately');
  return value;
};

test('an interrupted release retries the same deployment without uploading or promoting twice', async () => {
  let state;
  let uploads = 0;
  let promotions = 0;
  let verifications = 0;
  let belongsToCommit = true;
  const client = {
    find: () => state ? { deploymentId: 'deployment-for-v1.2.4' } : undefined,
    upload: () => {
      uploads++;
      state = 'VALIDATED';
      throw new Error('connection dropped after upload');
    },
    readState: () => state,
    assertCommit: () => {
      if (!belongsToCommit) throw new Error('wrong commit');
    },
    promote: () => {
      promotions++;
      state = 'PUBLISHED';
      throw new Error('connection dropped after promotion');
    },
    verify: () => {
      verifications++;
      if (verifications === 1) throw new Error('Central has not propagated the JVM artifact');
    },
  };

  await assert.rejects(publishDeployment(client, poll), /No staged Central deployment/);
  await assert.rejects(stageDeployment(client, poll), /connection dropped after upload/);
  await stageDeployment(client, poll);
  belongsToCommit = false;
  await assert.rejects(stageDeployment(client, poll), /wrong commit/);
  await assert.rejects(publishDeployment(client, poll), /wrong commit/);
  assert.equal(promotions, 0);
  belongsToCommit = true;
  await assert.rejects(publishDeployment(client, poll), /connection dropped after promotion/);
  await assert.rejects(publishDeployment(client, poll), /not propagated/);
  await publishDeployment(client, poll);
  assert.equal(uploads, 1);
  assert.equal(promotions, 1);
  assert.equal(verifications, 2);
});

test('commitlint checks a Conventional Commit squash subject', () => {
  for (const [subject, status] of [
    ['feat(api): add a public function', 0],
    ['fix!: remove the obsolete overload', 0],
    ['Updated the Maven packaging', 1],
  ]) {
    const result = spawnSync('node_modules/.bin/commitlint', [], { input: `${subject}\n`, encoding: 'utf8' });
    assert.equal(result.status, status, result.stdout + result.stderr);
  }
});

test('the production release entry point refuses pull requests and manual dispatch', () => {
  for (const event of ['pull_request', 'workflow_dispatch']) {
    const result = spawnSync(process.execPath, ['scripts/release.mjs'], {
      encoding: 'utf8',
      env: {
        PATH: process.env.PATH,
        GITHUB_ACTIONS: 'true',
        GITHUB_EVENT_NAME: event,
        GITHUB_REF: 'refs/heads/main',
      },
    });
    assert.equal(result.status, 1);
    assert.match(result.stderr, /Publication requires the verified main-branch CI push/);
  }
});
