import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { cpSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';

const repositoryRoot = process.cwd();

const PUBLICATION_WORKFLOWS = [
  'build.yml',
  'semantic-release.yml',
  'verify-release.yml',
  'publish-docs.yml',
];

const PUBLICATION_SECRETS = ['MAVEN_CENTRAL_USERNAME', 'MAVEN_CENTRAL_PASSWORD', 'MAVEN_SIGNING_KEY'];

const readWorkflow = (name) => readFileSync(join(repositoryRoot, '.github', 'workflows', name), 'utf8');

const loadWorkflows = () =>
  PUBLICATION_WORKFLOWS.map((name) => ({ name, content: readWorkflow(name) }));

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

/** The jobs of a workflow, keyed by job name. */
const jobsOf = (workflow) => {
  const lines = workflow.split('\n');
  const start = lines.findIndex((line) => /^jobs:\s*$/.test(line));
  assert.notEqual(start, -1, 'The workflow has no jobs.');
  const jobs = new Map();
  let current = null;
  for (const line of lines.slice(start + 1)) {
    const trimmed = line.trim();
    if (trimmed !== '' && !/^\s/.test(line) && !trimmed.startsWith('#')) {
      break;
    }
    const header = /^ {2}([A-Za-z0-9_-]+):\s*$/.exec(line);
    if (header) {
      current = header[1];
      jobs.set(current, []);
    } else if (current) {
      jobs.get(current).push(line);
    }
  }
  return jobs;
};

/** Fails when a workflow can reach the publication credentials without the release gate. */
const assertPublicationIsProtected = (workflows) => {
  for (const workflow of workflows) {
    assert.doesNotMatch(workflow.content, /pull_request_target/, workflow.name);
  }

  const release = jobsOf(workflows.find((workflow) => workflow.name === 'semantic-release.yml').content);
  const publish = release.get('publish');
  assert.ok(publish, 'The semantic release workflow has no publish job.');
  const published = publish.join('\n');
  assert.match(published, /github\.event_name == 'push'/);
  assert.match(published, /github\.ref == 'refs\/heads\/main'/);
  assert.match(published, /vars\.RELEASE_ENABLED == 'true'/);
  assert.match(published, /name: maven-central/);

  for (const secret of PUBLICATION_SECRETS) {
    const holders = [...release.entries()]
      .filter(([, lines]) => lines.join('\n').includes(`secrets.${secret}`))
      .map(([name]) => name);
    assert.deepEqual(holders, ['publish'], secret);
  }

  const build = jobsOf(workflows.find((workflow) => workflow.name === 'build.yml').content);
  const gate = build.get('release');
  assert.ok(gate, 'The CI workflow has no release job.');
  assert.match(gate.join('\n'), /needs\.ci-gate\.result == 'success'/);
};

/** Removes the condition that gates the publication job. */
const withoutPublishCondition = (content) => {
  const lines = content.split('\n');
  const job = lines.indexOf('  publish:');
  assert.notEqual(job, -1, 'The workflow has no publish job.');
  const condition = lines.findIndex((line, index) => index > job && line.startsWith('    if: '));
  assert.notEqual(condition, -1, 'The publish job has no condition.');
  lines.splice(condition, 1);
  return lines.join('\n');
};

/** Replaces the content of one workflow. */
const withWorkflow = (workflows, name, content) =>
  workflows.map((workflow) => (workflow.name === name ? { ...workflow, content } : workflow));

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
  assertPublicationIsProtected(loadWorkflows());
});

test('a publish job without the release gate fails the validation', () => {
  const workflows = loadWorkflows();
  const release = workflows.find((workflow) => workflow.name === 'semantic-release.yml');
  const broken = withWorkflow(
    workflows,
    release.name,
    withoutPublishCondition(release.content),
  );

  assert.throws(() => assertPublicationIsProtected(broken));
});

test('a publishing credential outside the publish job fails the validation', () => {
  const workflows = loadWorkflows();
  const release = workflows.find((workflow) => workflow.name === 'semantic-release.yml');
  const broken = withWorkflow(
    workflows,
    release.name,
    release.content.replace(
      '    - run: just release-dry-run',
      '    - run: just release-dry-run\n      env:\n' +
        '        MAVEN_CENTRAL_USERNAME: ${{ secrets.MAVEN_CENTRAL_USERNAME }}',
    ),
  );

  assert.throws(() => assertPublicationIsProtected(broken));
});

test('a pull request trigger that can reach the credentials fails the validation', () => {
  const workflows = loadWorkflows();
  const build = workflows.find((workflow) => workflow.name === 'build.yml');
  const broken = withWorkflow(
    workflows,
    build.name,
    build.content.replace('  pull_request: {}', '  pull_request_target: {}'),
  );

  assert.throws(() => assertPublicationIsProtected(broken));
});
