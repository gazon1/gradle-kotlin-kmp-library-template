import assert from 'node:assert/strict';
import { execFileSync, spawnSync } from 'node:child_process';
import { copyFileSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { assertJitpackBuild, assertJitpackMetadata } from './verify-jitpack.mjs';

const identity = { group: 'com.github.example.fixture', artifact: 'lib', version: 'v1.2.3' };
const sha = 'a'.repeat(40);
const metadataUrl = 'https://jitpack.io/com/github/example/fixture/lib/v1.2.3/lib-v1.2.3.module';
const redirect = (target) => {
  const module = `lib-${target}`;
  return {
    'available-at': {
      ...identity,
      module,
      url: `../../${module}/${identity.version}/${module}-${identity.version}.module`,
    },
  };
};
const metadata = (...variants) => ({
  component: { group: identity.group, module: identity.artifact, version: identity.version }, variants,
});

test('the shared workflow and consumer validator accepts only stable release tags', () => {
  for (const [version, expected] of [
    ['v1.2.3', 0], ['v0.0.0', 0], ['', 1], ['main', 1], ['1.2.3', 1],
    ['v1.2.3-rc.1', 1], ['v01.2.3', 1], ['refs/tags/v1.2.3', 1], ['v1.2.3\nmain', 1],
  ]) {
    const result = spawnSync('bash', ['.github/scripts/validate-release-tag.sh'], {
      encoding: 'utf8', env: { PATH: process.env.PATH, JITPACK_VERSION: version },
    });
    assert.equal(result.status, expected, version);
  }
});

test('JitPack must return the requested tag and commit', () => {
  const status = { version: identity.version, isTag: true, commit: sha };
  assert.doesNotThrow(() => assertJitpackBuild(status, identity.version, sha));
  for (const mismatch of [{ version: 'v1.2.4' }, { isTag: false }, { commit: 'b'.repeat(40) }]) {
    assert.throws(() => assertJitpackBuild({ ...status, ...mismatch }, identity.version, sha));
  }
});

test('metadata must redirect to the exact variants for the selected profile', () => {
  const jvm = redirect('jvm');
  const android = redirect('android');
  assert.doesNotThrow(() => assertJitpackMetadata(metadata(jvm), identity, 'jvm', metadataUrl));
  assert.doesNotThrow(() => assertJitpackMetadata(metadata(jvm, android), identity, 'android-jvm', metadataUrl));
  for (const variants of [[jvm], [android], [jvm, {
    'available-at': { ...android['available-at'], version: 'v1.2.4' },
  }], [jvm, {
    'available-at': { ...android['available-at'], group: 'com.example.library' },
  }], [jvm, {
    'available-at': { ...android['available-at'], url: 'https://repo.maven.apache.org/other.module' },
  }]]) {
    assert.throws(() => assertJitpackMetadata(metadata(...variants), identity, 'android-jvm', metadataUrl));
  }
  const unexpectedRuntime = {
    'available-at': { ...jvm['available-at'], url: 'https://repo.maven.apache.org/lib-jvm.module' },
  };
  assert.throws(() => assertJitpackMetadata(
    metadata(jvm, android, unexpectedRuntime), identity, 'android-jvm', metadataUrl,
  ), /does not redirect/);
});

test('JitPack root metadata must identify the expected Maven coordinates', () => {
  const expected = metadata(redirect('jvm'));
  for (const component of [
    { ...expected.component, group: 'com.github.example.other' },
    { ...expected.component, module: 'other-library' },
    { ...expected.component, version: 'v1.2.4' },
    { version: identity.version },
  ]) {
    assert.throws(() => assertJitpackMetadata({ ...expected, component }, identity, 'jvm', metadataUrl),
      /metadata does not describe/);
  }
});

test('JitPack build and artifact failures stop verification with the status and log URLs', () => {
  const directory = mkdtempSync(join(tmpdir(), 'jitpack-verification-'));
  const env = { PATH: process.env.PATH, JITPACK_VERSION: identity.version, GITHUB_REPOSITORY: 'example/fixture' };
  const git = (...args) => execFileSync('git', args, { cwd: directory, env });
  try {
    mkdirSync(join(directory, '.github/scripts'), { recursive: true });
    copyFileSync(new URL('../.github/scripts/validate-release-tag.sh', import.meta.url),
      join(directory, '.github/scripts/validate-release-tag.sh'));
    mkdirSync(join(directory, 'gradle'));
    writeFileSync(join(directory, 'gradle/library-profile.txt'), 'jvm\n');
    const wrapper = join(directory, 'gradlew');
    writeFileSync(wrapper, '#!/bin/sh\nexit 1\n');
    git('init', '-q');
    git('add', '.');
    git('-c', 'user.name=JitPack Verification', '-c', 'user.email=jitpack@example.test',
      'commit', '-qm', 'test: create a release fixture');
    git('tag', identity.version);

    for (const [metadataStatus, diagnostic] of [
      [404, /JitPack reports a failed build/],
      [403, /lib-v1\.2\.3\.module returned HTTP 403/],
    ]) {
      const mock = `
        globalThis.fetch = async (input) => {
          const url = new URL(input);
          if (url.href === ${JSON.stringify(metadataUrl)}) return new Response(null, { status: ${metadataStatus} });
          if (url.href === 'https://jitpack.io/api/builds/com.github.example/fixture/v1.2.3') {
            return Response.json({ status: 'Error' });
          }
          throw new Error('Unexpected request to ' + url);
        };
      `;
      const result = spawnSync(process.execPath, [
        '--import', `data:text/javascript,${encodeURIComponent(mock)}`,
        fileURLToPath(new URL('./verify-jitpack.mjs', import.meta.url)),
      ], { cwd: directory, env, encoding: 'utf8', timeout: 10_000 });
      assert.equal(result.status, 1, result.stderr);
      assert.match(result.stderr, diagnostic);
      assert.match(result.stderr, /JitPack build status: https:\/\/jitpack\.io\/api\/builds\//);
      assert.match(result.stderr, /Build log: https:\/\/jitpack\.io\/.*\/build\.log/);
    }

    writeFileSync(wrapper, '#!/bin/sh\nexit 0\n');
    const rejectRequests = 'globalThis.fetch = () => { throw new Error("Unexpected network request"); };';
    const dirty = spawnSync(process.execPath, [
      '--import', `data:text/javascript,${encodeURIComponent(rejectRequests)}`,
      fileURLToPath(new URL('./verify-jitpack.mjs', import.meta.url)),
    ], { cwd: directory, env, encoding: 'utf8', timeout: 10_000 });
    assert.equal(dirty.status, 1, dirty.stderr);
    assert.match(dirty.stderr, /Gradle Wrapper, settings and the consumer fixture must match/);
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
});
