import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { test } from 'node:test';

test('all required jobs must succeed', () => {
  for (const status of ['success', 'failure', 'cancelled', 'skipped', '']) {
    const result = spawnSync('bash', [
      '-c', 'source .github/scripts/ci-gate.sh; require_success "$@"',
      'ci-gate', 'tests=success', 'android=success', `android-fixture=${status}`, 'consumer=success',
    ], { encoding: 'utf8' });
    assert.equal(result.status, status === 'success' ? 0 : 1, result.stderr);
    if (status !== 'success') assert.match(result.stderr, /Required job android-fixture/);
  }
});
