import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { copyFileSync, cpSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { test } from 'node:test';

test('the ktlint lane fails when its executable is unavailable', () => {
  const result = spawnSync('just', ['lint'], {
    encoding: 'utf8',
    env: { ...process.env, KTLINT: 'ktlint-unavailable-for-test' },
  });
  assert.notEqual(result.status, 0);
  assert.match(result.stderr, /ktlint is required/);
});

test('ktlint checks and formats authored Kotlin while ignoring generated outputs', () => {
  const root = mkdtempSync(join(tmpdir(), 'ktlint-source-policy-'));
  try {
    for (const file of ['justfile', '.editorconfig']) copyFileSync(file, join(root, file));
    cpSync('.just', join(root, '.just'), { recursive: true });
    const writeInvalidKotlin = (relativePath) => {
      const file = join(root, relativePath);
      mkdirSync(dirname(file), { recursive: true });
      writeFileSync(file, 'fun f(  ) = 1   \n');
    };
    for (const file of [
      'lib/build/generated/Generated.kt', 'build-logic/.gradle/Cache.kt',
      'lib/src/generated/Generated.kt', 'docs/public/Published.kt', 'lib/src/explanation.md',
    ]) writeInvalidKotlin(file);
    const runQuality = (recipe) => spawnSync('just', [recipe], {
      cwd: join(root, 'lib', 'src'),
      encoding: 'utf8',
    });
    const ignored = runQuality('lint');
    assert.equal(ignored.status, 0, ignored.stdout + ignored.stderr);
    writeInvalidKotlin('lib/src/jvmMain/kotlin/Library.kt');
    const authored = runQuality('lint');
    assert.notEqual(authored.status, 0);
    assert.match(authored.stdout + authored.stderr, /Library\.kt/);
    const formatted = runQuality('format');
    assert.equal(formatted.status, 0, formatted.stdout + formatted.stderr);
    const rechecked = runQuality('lint');
    assert.equal(rechecked.status, 0, rechecked.stdout + rechecked.stderr);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});
