import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { test } from 'node:test';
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
const metadata = (...variants) => ({ component: { version: identity.version }, variants });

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
