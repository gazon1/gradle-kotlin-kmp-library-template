import assert from 'node:assert/strict';
import { execFileSync, spawnSync } from 'node:child_process';
import { copyFileSync, mkdirSync, mkdtempSync, readFileSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import { fileURLToPath, pathToFileURL } from 'node:url';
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

const pollTwice = async (operation, done) => {
  for (let attempt = 0; attempt < 2; attempt++) {
    const value = await operation();
    if (done(value)) return value;
  }
  throw new Error('Polling deadline reached');
};

test('a retry finds the original upload after the Portal search index catches up', async () => {
  let uploads = 0;
  let lookupsSinceUpload = 0;
  const client = {
    find: () => uploads && ++lookupsSinceUpload >= 5 ? { deploymentId: 'original-upload' } : undefined,
    reserveUpload: () => {},
    upload: () => {
      assert.equal(++uploads, 1, 'An ambiguous upload must not be submitted again');
      throw new Error('connection dropped after upload');
    },
    readState: () => 'VALIDATED',
    assertCommit: (id, state) => assert.deepEqual([id, state], ['original-upload', 'VALIDATED']),
  };

  await assert.rejects(stageDeployment(client, pollTwice, { allowUpload: true }), /Cannot reconcile Central upload/);
  await stageDeployment(client, pollTwice);
  assert.equal(uploads, 1);
  assert.equal(lookupsSinceUpload, 5);
});

test('an empty Portal search on a retry leaves the upload unresolved', async () => {
  const client = {
    deploymentName: 'com.example-lib-1.2.4',
    find: () => undefined,
    upload: () => assert.fail('An empty search cannot authorize another upload'),
  };

  await assert.rejects(stageDeployment(client, pollTwice), {
    message: /Cannot reconcile Central upload for com\.example-lib-1\.2\.4.*recovery runbook/,
  });
});

test('a different first-attempt run reconciles a delayed upload for the same Maven coordinates', async () => {
  const operations = [];
  let reserved = false;
  let searches = 0;
  const clientFor = (commit) => ({
    find: () => ++searches === 5 ? { deploymentId: 'original-upload' } : undefined,
    reserveUpload: () => {
      operations.push(`reserve ${commit}`);
      if (reserved) throw new Error('An upload is already recorded for these coordinates');
      reserved = true;
    },
    upload: () => {
      operations.push(`upload ${commit}`);
      throw new Error('connection dropped after upload');
    },
    readState: () => 'VALIDATED',
    assertCommit: (id) => {
      assert.equal(id, 'original-upload');
      if (commit !== 'original') throw new Error('wrong commit');
    },
  });

  await assert.rejects(stageDeployment(clientFor('original'), pollTwice, { allowUpload: true }), /Cannot reconcile Central upload/);
  await assert.rejects(stageDeployment(clientFor('newer'), pollTwice, { allowUpload: true }), /wrong commit/);
  assert.deepEqual(operations, ['reserve original', 'upload original', 'reserve newer']);
});

test('an ambiguous upload reservation never authorizes a Central write', async () => {
  const operations = [];
  const client = {
    find: () => undefined,
    reserveUpload: () => {
      operations.push('reserve');
      throw new Error('connection dropped while recording upload intent');
    },
    upload: () => operations.push('upload'),
  };

  await assert.rejects(stageDeployment(client, pollTwice, { allowUpload: true }), /Cannot reconcile Central upload/);
  assert.deepEqual(operations, ['reserve']);
});

test('Central prepare uses one GitHub upload ref for the same coordinates across commits', () => {
  const directory = mkdtempSync(join(tmpdir(), 'central-upload-intent-'));
  const module = new URL('./central-release.mjs', import.meta.url).href;
  try {
    mkdirSync(join(directory, 'lib/build/publication'), { recursive: true });
    writeFileSync(join(directory, 'lib/build/publication/identity.json'), JSON.stringify({
      group: 'com.example', artifact: 'lib', version: '1.2.4',
    }));
    writeFileSync(join(directory, 'gradlew'), `#!/bin/sh
case "$1" in
  :lib:publicationIdentity) exit 0 ;;
  :lib:publishToMavenCentral) printf '%s\\n' "$*" >> uploads; exit 1 ;;
  *) exit 1 ;;
esac
`, { mode: 0o700 });
    const result = spawnSync(process.execPath, ['--input-type=module', '-e', `
      import assert from 'node:assert/strict';
      import { readFileSync } from 'node:fs';
      import { prepare } from ${JSON.stringify(module)};

      const original = 'a'.repeat(40);
      const newer = 'b'.repeat(40);
      const env = {
        GITHUB_API_URL: 'https://github-api.example.test', GITHUB_REPOSITORY: 'test/library',
        GITHUB_TOKEN: 'test-token', GITHUB_RUN_ATTEMPT: '1',
      };
      const reservations = [];
      const deployment = { deploymentId: 'first', deploymentName: 'com.example-lib-1.2.4' };
      let searches = 0;
      let listedDeployments;
      let pomVersion = '1.2.4';
      globalThis.fetch = async (input, options) => {
        const url = new URL(input);
        if (url.origin === env.GITHUB_API_URL) {
          assert.equal(url.pathname, '/repos/test/library/git/refs');
          assert.equal(options.method, 'POST');
          assert.equal(options.redirect, 'error');
          assert.equal(options.headers.authorization, 'Bearer test-token');
          const { ref, sha } = JSON.parse(options.body);
          assert.match(ref, /^refs\\/heads\\/central-upload\\/1\\.2\\.4-[a-f0-9]{64}$/);
          reservations.push({ ref, sha });
          const status = reservations.length === 1 ? 201 : 422;
          return Response.json({ ref, object: { sha } }, { status });
        }

        assert.equal(url.origin, 'https://central.sonatype.com');
        assert.notEqual(options.headers.authorization, 'Bearer test-token');
        switch (url.pathname) {
          case '/api/v1/publisher/deployments':
            return Response.json({ pageCount: 1, deployments: listedDeployments ?? (++searches % 2 === 0 ? [deployment] : []) });
          case '/api/v1/publisher/status':
            return Response.json({ deploymentState: 'VALIDATED' });
          case '/api/v1/publisher/deployment/first/download/com/example/lib/1.2.4/lib-1.2.4.pom':
            return new Response('<project><groupId>com.example</groupId><artifactId>lib</artifactId>' +
              '<version>' + pomVersion + '</version><scm><tag>' + original + '</tag></scm></project>');
          default: assert.fail('Unexpected request to ' + url);
        }
      };

      await prepare({}, { nextRelease: { version: '1.2.4', gitHead: original }, env });
      await assert.rejects(prepare({}, { nextRelease: { version: '1.2.4', gitHead: newer }, env }), /does not match/);
      const context = { nextRelease: { version: '1.2.4', gitHead: original }, env };
      listedDeployments = [deployment];
      pomVersion = '1.2.5';
      await assert.rejects(prepare({}, context), /does not match/);
      listedDeployments = [deployment, { ...deployment, deploymentId: 'duplicate' }];
      await assert.rejects(prepare({}, context), /Resolve duplicate deployments/);
      assert.deepEqual(reservations.map(({ sha }) => sha), [original, newer]);
      assert.equal(reservations[0].ref, reservations[1].ref);
      assert.equal(readFileSync('uploads', 'utf8').trim().split('\\n').length, 1);
      assert.match(readFileSync('uploads', 'utf8'), new RegExp('-PreleaseCommit=' + original));
    `], {
      cwd: directory, encoding: 'utf8', timeout: 10_000,
      env: { PATH: process.env.PATH, MAVEN_CENTRAL_USERNAME: 'test-user', MAVEN_CENTRAL_PASSWORD: 'test-password' },
    });
    assert.equal(result.status, 0, result.stderr + result.stdout);
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
});

test('a tagged retry observes an accepted promotion whose status is still VALIDATED', async () => {
  let promotions = 0;
  let readsSincePromotion = 0;
  const checkedStates = [];
  const client = {
    find: () => ({ deploymentId: 'original-upload' }),
    readState: () => promotions && ++readsSincePromotion >= 5 ? 'PUBLISHED' : 'VALIDATED',
    assertCommit: (id, state) => checkedStates.push([id, state]),
    promote: () => {
      assert.equal(++promotions, 1, 'An ambiguous promotion must not be submitted again');
      throw new Error('connection dropped after promotion');
    },
    verify: () => assert.equal(readsSincePromotion, 5, 'Verify only after Central reports publication'),
  };

  await assert.rejects(publishDeployment(client, pollTwice, { allowPromotion: true }), /Cannot reconcile Central promotion/);
  await publishDeployment(client, pollTwice);
  assert.equal(promotions, 1);
  assert.deepEqual(checkedStates, [
    ['original-upload', 'VALIDATED'], ['original-upload', 'VALIDATED'], ['original-upload', 'PUBLISHED'],
  ]);
});

test('a tagged retry stops when Central cannot confirm promotion', async () => {
  const client = {
    find: () => ({ deploymentId: 'original-upload' }),
    readState: () => 'VALIDATED',
    assertCommit: () => {},
    promote: () => assert.fail('An unchanged status cannot authorize another promotion'),
    verify: () => assert.fail('The deployment has not published'),
  };

  await assert.rejects(publishDeployment(client, pollTwice), {
    message: /Cannot reconcile Central promotion for original-upload.*recovery runbook/,
  });
});

test('an interrupted release retries the same deployment without uploading or promoting twice', async () => {
  let state;
  let uploads = 0;
  let promotions = 0;
  let verifications = 0;
  let belongsToCommit = true;
  const client = {
    find: () => state ? { deploymentId: 'deployment-for-v1.2.4' } : undefined,
    reserveUpload: () => {},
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

  await stageDeployment(client, poll, { allowUpload: true });
  await stageDeployment(client, poll);
  belongsToCommit = false;
  await assert.rejects(stageDeployment(client, poll), /wrong commit/);
  await assert.rejects(publishDeployment(client, poll, { allowPromotion: true }), /wrong commit/);
  assert.equal(promotions, 0);
  belongsToCommit = true;
  await assert.rejects(publishDeployment(client, poll, { allowPromotion: true }), /not propagated/);
  await publishDeployment(client, poll, { allowPromotion: true });
  assert.equal(uploads, 1);
  assert.equal(promotions, 1);
  assert.equal(verifications, 2);
});

test('a Gradle consumer does not inherit release or signing credentials', () => {
  const directory = mkdtempSync(join(tmpdir(), 'consumer-credentials-'));
  const secrets = [
    'GITHUB_TOKEN', 'GH_TOKEN', 'MISE_GITHUB_TOKEN', 'MAVEN_CENTRAL_USERNAME', 'MAVEN_CENTRAL_PASSWORD',
    'ORG_GRADLE_PROJECT_mavenCentralUsername', 'ORG_GRADLE_PROJECT_mavenCentralPassword',
    'ORG_GRADLE_PROJECT_signingInMemoryKey', 'ORG_GRADLE_PROJECT_signingInMemoryKeyPassword',
    'ORG_GRADLE_PROJECT_signingInMemoryKeyId',
  ];
  try {
    writeFileSync(join(directory, 'gradlew'), '#!/bin/sh\nenv\n', { mode: 0o700 });
    const helper = new URL('./verify-consumer.mjs', import.meta.url).href;
    const result = spawnSync(process.execPath, ['--input-type=module', '-e', `
      import { gradle } from ${JSON.stringify(helper)};
      gradle(':verifyPublishedLibrary');
    `], {
      cwd: directory,
      encoding: 'utf8',
      env: { PATH: process.env.PATH, ...Object.fromEntries(secrets.map((key) => [key, 'test-only'])) },
    });
    assert.equal(result.status, 0, result.stderr);
    const forwarded = result.stdout.split('\n').map((line) => line.split('=')[0]);
    assert.deepEqual(secrets.filter((key) => forwarded.includes(key)), []);
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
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

test('lint-commits validates GitHub PR and push histories', async (t) => {
  const directory = mkdtempSync(join(tmpdir(), 'lint-commit-history-'));
  const env = { PATH: process.env.PATH, GIT_CONFIG_GLOBAL: '/dev/null', GIT_CONFIG_NOSYSTEM: '1' };
  const git = (...args) => execFileSync('git', args, { cwd: directory, env, encoding: 'utf8' }).trim();
  const sha = () => git('rev-parse', 'HEAD');
  const commit = (subject) => {
    git('commit', '-q', '--allow-empty', '-m', subject);
    return sha();
  };
  try {
    copyFileSync(new URL('../commitlint.config.mjs', import.meta.url), join(directory, 'commitlint.config.mjs'));
    symlinkSync(new URL('../node_modules/', import.meta.url), join(directory, 'node_modules'), 'dir');
    git('init', '-q', '--initial-branch=main');
    git('config', 'user.name', 'Commit Lint');
    git('config', 'user.email', 'lint@example.test');
    const root = commit('chore: establish the history');
    git('switch', '-q', '-c', 'topic');
    const first = commit('feat: add a calculation');
    const second = commit('fix: handle an empty input');

    git('switch', '-q', '-c', 'side', first);
    commit('test: cover the new calculation');
    git('switch', '-q', 'topic');
    git('merge', '-q', '--no-ff', '-m', '.', 'side');
    const merged = sha();

    git('switch', '-q', '-c', 'invalid-side', first);
    const invalid = commit('.');
    const afterInvalid = commit('fix: correct the rounding');
    git('switch', '-q', 'topic');
    git('merge', '-q', '--no-ff', '-m', 'Merge branch invalid-side', 'invalid-side');
    const mergedWithInvalidCommit = sha();

    git('switch', '-q', '--orphan', 'invalid-root');
    const invalidRoot = commit('.');
    git('switch', '-q', 'main');
    const updatedBase = commit('legacy commit already on main');

    const lint = (event, payload, expected) => {
      const eventPath = join(directory, 'event.json');
      writeFileSync(eventPath, JSON.stringify(payload));
      const script = fileURLToPath(new URL('./lint-commits.mjs', import.meta.url));
      const result = spawnSync(process.execPath, [script], {
        cwd: directory, encoding: 'utf8', timeout: 10_000,
        env: { ...env, GITHUB_EVENT_NAME: event, GITHUB_EVENT_PATH: eventPath },
      });
      assert.equal(result.status, expected, result.error?.message ?? result.stdout + result.stderr);
      if (expected !== 0) assert.match(result.stdout, /\[type-empty\]/);
    };
    const pr = (head, title = 'feat: add calculations') => ({
      pull_request: { title, base: { sha: updatedBase }, head: { sha: head } },
    });

    for (const [label, head, title, expected] of [
      ['one PR commit', first, undefined, 0],
      ['multiple PR commits', second, undefined, 0],
      ['PR merge with an arbitrary merge message', merged, undefined, 0],
      ['invalid ordinary PR commit', invalid, undefined, 1],
      ['invalid ordinary commit brought in by a PR merge', mergedWithInvalidCommit, undefined, 1],
      ['invalid PR title', second, '.', 1],
    ]) {
      await t.test(label, () => lint('pull_request', pr(head, title), expected));
    }
    await t.test('a new invalid commit is rejected in the profile migration PR', () => {
      lint('pull_request', {
        ...pr(invalid),
        number: 19,
        repository: { full_name: 'gazon1/gradle-kotlin-kmp-library-template' },
      }, 1);
    });
    for (const [label, before, after, expected] of [
      ['correct push range', root, second, 0],
      ['push excludes the before commit', invalid, afterInvalid, 0],
      ['invalid ordinary commit in a push range', first, invalid, 1],
      ['first push with a correct commit', '0'.repeat(40), root, 0],
      ['first push with an invalid commit', '0'.repeat(40), invalidRoot, 1],
    ]) {
      await t.test(label, () => lint('push', { before, after }, expected));
    }
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
});

test('the release entry point requires the verified main push and recovers an existing tag', () => {
  const directory = mkdtempSync(join(tmpdir(), 'release-existing-tag-'));
  const env = { PATH: process.env.PATH };
  const git = (...args) => execFileSync('git', args, { cwd: directory, env, encoding: 'utf8' }).trim();
  try {
    git('init', '-q', '--initial-branch=main');
    git('-c', 'user.name=Release Policy', '-c', 'user.email=policy@example.test',
      'commit', '-q', '--allow-empty', '-m', 'feat: establish a release');
    git('tag', 'v1.0.0');
    const output = join(directory, 'output');
    const releaseEnv = {
      ...env, GITHUB_ACTIONS: 'true', GITHUB_EVENT_NAME: 'push', GITHUB_REF: 'refs/heads/main',
      GITHUB_SHA: git('rev-parse', 'HEAD'), GITHUB_REPOSITORY: 'test/library',
      GITHUB_WORKFLOW_REF: 'test/library/.github/workflows/build.yml@refs/heads/main',
      GITHUB_API_URL: 'https://github-api.example.test', GITHUB_TOKEN: 'test-token', GITHUB_OUTPUT: output,
    };
    const module = new URL('./release.mjs', import.meta.url).href;
    const run = (draft, overrides = {}) => spawnSync(process.execPath, ['--input-type=module', '-e', `
      import assert from 'node:assert/strict';
      globalThis.fetch = async (url, options) => {
        assert.equal(url, 'https://github-api.example.test/repos/test/library/releases/tags/v1.0.0');
        assert.equal(options.method ?? 'GET', 'GET');
        return Response.json({ draft: ${draft} });
      };
      await import(${JSON.stringify(module)});
    `], { cwd: directory, env: { ...releaseEnv, ...overrides }, encoding: 'utf8', timeout: 10_000 });

    for (const overrides of [
      { GITHUB_EVENT_NAME: 'pull_request' },
      { GITHUB_EVENT_NAME: 'workflow_dispatch' },
      { GITHUB_REF: 'refs/heads/unverified' },
      { GITHUB_SHA: 'a'.repeat(40) },
      { GITHUB_WORKFLOW_REF: 'test/library/.github/workflows/semantic-release.yml@refs/heads/main' },
    ]) {
      const rejected = run(false, overrides);
      assert.equal(rejected.status, 1, rejected.stderr);
      assert.match(rejected.stderr, /Publication requires the verified main-branch CI push/);
    }
    const unpublished = run(true);
    assert.equal(unpublished.status, 1, unpublished.stderr);
    assert.match(unpublished.stderr, /GitHub release for v1\.0\.0 is missing or unpublished/);
    const published = run(false);
    assert.equal(published.status, 0, published.stderr);
    assert.equal(readFileSync(output, 'utf8'), 'tag=v1.0.0\n');
    assert.equal(git('tag'), 'v1.0.0');

    git('tag', 'v1.0.1');
    const duplicate = run(false);
    assert.equal(duplicate.status, 1, duplicate.stderr);
    assert.match(duplicate.stderr, /release commit has multiple version tags/);
    assert.equal(readFileSync(output, 'utf8'), 'tag=v1.0.0\n');
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
});
