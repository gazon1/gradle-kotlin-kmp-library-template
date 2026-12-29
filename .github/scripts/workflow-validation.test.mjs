import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { cpSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';

const repositoryRoot = process.cwd();

const copyRepository = () => {
  const root = mkdtempSync(join(tmpdir(), 'workflow-validation-'));
  cpSync(join(repositoryRoot, '.github'), join(root, '.github'), { recursive: true });
  cpSync(join(repositoryRoot, 'scripts'), join(root, 'scripts'), { recursive: true });
  mkdirSync(join(root, 'gradle'), { recursive: true });
  cpSync(
    join(repositoryRoot, 'gradle', 'library-profile.txt'),
    join(root, 'gradle', 'library-profile.txt'),
  );
  return root;
};

const runDriftCheck = (root) =>
  spawnSync('bash', [join(root, 'scripts', 'check-workflow-drift.sh')], {
    cwd: root,
    encoding: 'utf8',
  });

const jobsOf = (workflow) => {
  const lines = workflow.split('\n');
  const start = lines.indexOf('jobs:');
  assert.notEqual(start, -1, 'The workflow has no jobs.');
  const jobs = new Map();
  let current = null;
  for (const line of lines.slice(start + 1)) {
    const header = /^ {2}([A-Za-z0-9_-]+):\s*$/.exec(line);
    if (header) {
      current = header[1];
      jobs.set(current, []);
      continue;
    }
    if (current) jobs.get(current).push(line);
  }
  return jobs;
};

test('the committed workflows match the generated sources', () => {
  const result = runDriftCheck(repositoryRoot);

  assert.equal(result.status, 0, result.stdout + result.stderr);
});

test('a drifted workflow fails the drift check', () => {
  const root = copyRepository();
  try {
    const workflow = join(root, '.github', 'workflows', 'build.yml');
    writeFileSync(workflow, `${readFileSync(workflow, 'utf8')}# drifted\n`);
    const result = runDriftCheck(root);

    assert.notEqual(result.status, 0);
    assert.match(result.stdout + result.stderr, /build\.yml/);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test('an action that is missing from the lock fails the workflow generation', () => {
  const root = copyRepository();
  try {
    const lock = join(root, '.github', 'pkl', 'actions.lock.yml');
    const entries = readFileSync(lock, 'utf8')
      .split('\n')
      .filter((line) => !line.includes('gradle/actions/setup-gradle'));
    writeFileSync(lock, entries.join('\n'));
    const result = runDriftCheck(root);

    assert.notEqual(result.status, 0);
    assert.match(result.stdout + result.stderr, /Missing action lock entry/);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test('an action without a full commit SHA fails the lock validation', () => {
  const root = copyRepository();
  try {
    const lock = join(root, '.github', 'pkl', 'actions.lock.yml');
    writeFileSync(
      lock,
      readFileSync(lock, 'utf8').replace(
        /gradle\/actions\/setup-gradle@[0-9a-f]{40}/,
        'gradle/actions/setup-gradle@abc1234',
      ),
    );
    const result = runDriftCheck(root);

    assert.notEqual(result.status, 0);
    assert.match(result.stdout + result.stderr, /full SHA/);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test('an untrusted pull request cannot reach the publication credentials', () => {
  const workflows = ['build.yml', 'semantic-release.yml', 'verify-release.yml', 'publish-docs.yml']
    .map((name) => ({
      name,
      content: readFileSync(join(repositoryRoot, '.github', 'workflows', name), 'utf8'),
    }));

  for (const workflow of workflows) {
    assert.doesNotMatch(workflow.content, /pull_request_target/, workflow.name);
  }

  const release = jobsOf(
    workflows.find((workflow) => workflow.name === 'semantic-release.yml').content,
  );
  const publish = release.get('publish').join('\n');
  assert.match(publish, /github\.event_name == 'push'/);
  assert.match(publish, /github\.ref == 'refs\/heads\/main'/);
  assert.match(publish, /vars\.RELEASE_ENABLED == 'true'/);
  assert.match(publish, /name: maven-central/);

  const secrets = ['MAVEN_CENTRAL_USERNAME', 'MAVEN_CENTRAL_PASSWORD', 'MAVEN_SIGNING_KEY'];
  for (const secret of secrets) {
    const holders = [...release.entries()]
      .filter(([, lines]) => lines.join('\n').includes(`secrets.${secret}`))
      .map(([name]) => name);
    assert.deepEqual(holders, ['publish'], secret);
  }

  const build = jobsOf(workflows.find((workflow) => workflow.name === 'build.yml').content);
  assert.match(build.get('release').join('\n'), /needs\.ci-gate\.result == 'success'/);
});
