import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { cpSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';

const repositoryRoot = process.cwd();

/** The Pkl module every committed workflow is generated from. */
const WORKFLOW_MODULES = {
  'build.yml': 'Build.pkl',
  'semantic-release.yml': 'Release.pkl',
  'verify-release.yml': 'VerifyRelease.pkl',
  'publish-docs.yml': 'Docs.pkl',
};

const PUBLICATION_SECRETS = ['MAVEN_CENTRAL_USERNAME', 'MAVEN_CENTRAL_PASSWORD', 'MAVEN_SIGNING_KEY'];

/** Evaluates a Pkl module and returns it as a plain object. */
const evaluate = (root, module) => {
  const result = spawnSync('pkl', ['eval', '--format', 'json', `.github/pkl/${module}`], {
    cwd: root,
    encoding: 'utf8',
  });
  assert.ok(!result.error, `pkl is required to evaluate the workflow sources: ${result.error?.message}`);
  assert.equal(result.status, 0, result.stdout + result.stderr);
  try {
    return JSON.parse(result.stdout);
  } catch {
    throw new Error(`pkl did not return JSON for ${module}: ${result.stdout}`);
  }
};

/** Evaluates every workflow module of a repository copy. */
const evaluateWorkflows = (root) =>
  Object.entries(WORKFLOW_MODULES).map(([name, module]) => ({ name, workflow: evaluate(root, module) }));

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

/** Replaces a fragment of a Pkl source in a repository copy. */
const mutatePkl = (root, module, from, to) => {
  const path = join(root, '.github', 'pkl', module);
  const content = readFileSync(path, 'utf8');
  assert.ok(content.includes(from), `The Pkl source does not contain: ${from}`);
  writeFileSync(path, content.replace(from, to));
};

const runDriftCheck = (root) =>
  spawnSync('bash', [join(root, 'scripts', 'check-workflow-drift.sh')], {
    cwd: root,
    encoding: 'utf8',
  });

/** Every string of a workflow fragment. */
const stringsOf = (value) => {
  if (typeof value === 'string') {
    return [value];
  }
  if (Array.isArray(value)) {
    return value.flatMap(stringsOf);
  }
  if (value && typeof value === 'object') {
    return Object.values(value).flatMap(stringsOf);
  }
  return [];
};

/** Fails when a workflow can reach the publication credentials without the release gate. */
const assertPublicationIsProtected = (workflows) => {
  for (const { name, workflow } of workflows) {
    assert.ok(
      !('pull_request_target' in workflow.on),
      `${name} must not run on a pull request target event.`,
    );
  }

  const release = workflows.find((entry) => entry.name === 'semantic-release.yml').workflow;
  const publish = release.jobs.publish;
  assert.ok(publish, 'The semantic release workflow has no publish job.');
  assert.match(publish.if ?? '', /github\.event_name == 'push'/);
  assert.match(publish.if ?? '', /github\.ref == 'refs\/heads\/main'/);
  assert.match(publish.if ?? '', /vars\.RELEASE_ENABLED == 'true'/);
  assert.equal(publish.environment?.name, 'maven-central');

  for (const secret of PUBLICATION_SECRETS) {
    const holders = Object.entries(release.jobs)
      .filter(([, job]) => stringsOf(job).some((value) => value.includes(`secrets.${secret}`)))
      .map(([name]) => name);
    assert.deepEqual(holders, ['publish'], secret);
  }

  const build = workflows.find((entry) => entry.name === 'build.yml').workflow;
  const gate = build.jobs.release;
  assert.ok(gate, 'The CI workflow has no release job.');
  assert.match(gate.if ?? '', /needs\.ci-gate\.result == 'success'/);
  assert.deepEqual(gate.needs, ['ci-gate']);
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

test('the publication credentials stay behind the release gate', () => {
  assertPublicationIsProtected(evaluateWorkflows(repositoryRoot));
});

test('a publish job without the release gate fails the validation', () => {
  const root = copyRepository();
  try {
    mutatePkl(
      root,
      'Policy.pkl',
      `hidden publication = trustedPush + " && vars.RELEASE_ENABLED == 'true'"`,
      'hidden publication = trustedPush',
    );
    const workflows = evaluateWorkflows(root);

    assert.throws(() => assertPublicationIsProtected(workflows));
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test('a publishing credential outside the publish job fails the validation', () => {
  const root = copyRepository();
  try {
    mutatePkl(
      root,
      'Release.pkl',
      'new { run = "just release-dry-run" }',
      'new { run = "just release-dry-run"; env { MAVEN_CENTRAL_USERNAME = "${{ secrets.MAVEN_CENTRAL_USERNAME }}" } }',
    );
    const workflows = evaluateWorkflows(root);

    assert.throws(() => assertPublicationIsProtected(workflows));
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test('a pull request trigger that can reach the credentials fails the validation', () => {
  const root = copyRepository();
  try {
    mutatePkl(root, 'Build.pkl', '["pull_request"]', '["pull_request_target"]');
    const workflows = evaluateWorkflows(root);

    assert.throws(() => assertPublicationIsProtected(workflows));
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test('a release that ignores the CI gate fails the validation', () => {
  const root = copyRepository();
  try {
    mutatePkl(
      root,
      'Policy.pkl',
      "hidden releaseCondition = \"${{ needs.ci-gate.result == 'success' && \" + publication + \" }}\"",
      'hidden releaseCondition = "${{ " + publication + " }}"',
    );
    const workflows = evaluateWorkflows(root);

    assert.throws(() => assertPublicationIsProtected(workflows));
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});
