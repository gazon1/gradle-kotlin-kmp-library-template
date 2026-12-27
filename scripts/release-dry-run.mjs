import { execFileSync } from 'node:child_process';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { pathToFileURL } from 'node:url';
import semanticRelease from 'semantic-release';
import { releaseConfiguration } from '../release.config.mjs';

const directory = mkdtempSync(join(tmpdir(), 'library-release-preview-'));
try {
  const remote = join(directory, 'remote.git');
  const checkout = join(directory, 'checkout');
  execFileSync('git', ['clone', '--bare', '--no-local', '.', remote]);
  const head = execFileSync('git', ['rev-parse', 'HEAD'], { encoding: 'utf8' }).trim();
  execFileSync('git', ['--git-dir', remote, 'update-ref', 'refs/heads/main', head]);
  execFileSync('git', ['clone', '--branch', 'main', remote, checkout]);
  await semanticRelease({
    ...releaseConfiguration({ preview: true }),
    repositoryUrl: pathToFileURL(remote).href,
    dryRun: true,
    ci: false,
  }, { cwd: checkout, env: { PATH: process.env.PATH } });
} finally {
  rmSync(directory, { recursive: true, force: true });
}
