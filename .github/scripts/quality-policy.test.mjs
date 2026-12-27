import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { copyFileSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { test } from 'node:test';

test('the ktlint lane fails when its executable is unavailable', () => {
  const result = spawnSync('make', ['lint', 'KTLINT=ktlint-unavailable-for-test'], { encoding: 'utf8' });
  assert.notEqual(result.status, 0);
  assert.match(result.stderr, /ktlint is required/);
});

test('ktlint checks authored Kotlin and ignores generated outputs', () => {
  const root = mkdtempSync(join(tmpdir(), 'ktlint-source-policy-'));
  try {
    for (const file of ['Makefile', '.editorconfig']) copyFileSync(file, join(root, file));
    const writeInvalidKotlin = (relativePath) => {
      const file = join(root, relativePath);
      mkdirSync(dirname(file), { recursive: true });
      writeFileSync(file, 'fun f(  ) = 1   \n');
    };
    for (const file of [
      'lib/build/generated/Generated.kt', 'build-logic/.gradle/Cache.kt',
      'lib/src/generated/Generated.kt', 'docs/public/Published.kt', 'lib/src/explanation.md',
    ]) writeInvalidKotlin(file);
    const runLint = () => spawnSync('make', ['lint'], { cwd: root, encoding: 'utf8' });
    const ignored = runLint();
    assert.equal(ignored.status, 0, ignored.stdout + ignored.stderr);
    writeInvalidKotlin('lib/src/jvmMain/kotlin/Library.kt');
    const authored = runLint();
    assert.notEqual(authored.status, 0);
    assert.match(authored.stdout + authored.stderr, /Library\.kt/);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});
