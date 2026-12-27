import { execFileSync } from 'node:child_process';
import { setTimeout as sleep } from 'node:timers/promises';
import { verifyConsumer } from './verify-consumer.mjs';

const jitpack = 'https://jitpack.io';
const git = (...args) => execFileSync('git', args, { encoding: 'utf8' }).trim();

if (import.meta.main) await verifyJitpack();

async function verifyJitpack() {
  const version = process.env.JITPACK_VERSION;
  execFileSync('bash', ['.github/scripts/validate-release-tag.sh'], { stdio: 'inherit' });
  const sha = git('rev-parse', `refs/tags/${version}^{commit}`);
  if (git('rev-parse', 'HEAD') !== sha) {
    throw new Error(`Check out ${version} before verifying it.`);
  }

  const origin = process.env.GITHUB_REPOSITORY ?? git('remote', 'get-url', 'origin')
    .match(/^(?:https:\/\/github\.com\/|git@github\.com:|ssh:\/\/git@github\.com\/)([^/]+\/[^/]+?)(?:\.git)?$/)?.[1];
  if (!origin || !/^[\w-]+\/[\w.-]+$/.test(origin)) throw new Error('A public GitHub origin is required.');

  const [owner, repository] = origin.split('/');
  const identity = { group: `com.github.${owner}.${repository}`, artifact: 'lib', version };
  const root = `${jitpack}/com/github/${origin}`;
  const metadataUrl = `${root}/${identity.artifact}/${version}/${identity.artifact}-${version}.module`;
  const statusUrl = `${jitpack}/api/builds/com.github.${owner}/${repository}/${version}`;
  const logUrl = `${root}/${version}/build.log`;
  if (execFileSync('git', ['status', '--porcelain', '--', 'gradlew', 'gradle', 'verification/consumer']).length) {
    throw new Error('Gradle Wrapper, settings and the consumer fixture must match the checked-out release tag.');
  }
  const profile = git('show', `${sha}:gradle/library-profile.txt`);

  try {
    await waitForJitpack({ metadataUrl, statusUrl, sha, identity, profile });
    verifyConsumer(identity, jitpack, profile);
  } catch (error) {
    throw new Error(`${error.message}\nJitPack build status: ${statusUrl}\nBuild log: ${logUrl}`, { cause: error });
  }
  console.log(`Verified ${origin} ${version} (${sha}) on JitPack for the ${profile} profile.`);
}

async function request(url) {
  try {
    const response = await fetch(url, { signal: AbortSignal.timeout(45_000), redirect: 'error' });
    if (response.ok) return response.json();
    await response.body?.cancel();
    if (![404, 408, 429].includes(response.status) && response.status < 500) {
      throw new Error(`${url} returned HTTP ${response.status}`);
    }
  } catch (error) {
    if (!(error instanceof TypeError) && error.name !== 'TimeoutError') throw error;
  }
}

async function waitForJitpack({ metadataUrl, statusUrl, sha, identity, profile }) {
  const deadline = Date.now() + 20 * 60_000;
  console.log(`Waiting for ${identity.version} Gradle metadata from JitPack.`);
  do {
    // Requesting the module starts the on-demand build if needed.
    const metadata = await request(metadataUrl);
    const status = await request(statusUrl);
    if (status?.status?.toLowerCase() === 'error') throw new Error('JitPack reports a failed build.');
    if (status?.status === 'ok') {
      assertJitpackBuild(status, identity.version, sha);
      if (metadata) {
        assertJitpackMetadata(metadata, identity, profile, metadataUrl);
        return;
      }
    }
    await sleep(15_000);
  } while (Date.now() < deadline);
  throw new Error('JitPack did not provide the tagged Gradle metadata before the timeout.');
}

export function assertJitpackBuild(status, version, sha) {
  if (status.version !== version || status.isTag !== true || status.commit !== sha) {
    throw new Error('JitPack built a different version or commit from the checked-out release tag.');
  }
}

export function assertJitpackMetadata(metadata, identity, profile, metadataUrl) {
  const { group, artifact, version } = identity;
  const { component, variants } = metadata;
  if (component?.group !== group || component.module !== artifact || component.version !== version) {
    throw new Error(`JitPack metadata does not describe ${group}:${artifact}:${version}.`);
  }
  const redirects = variants?.flatMap((variant) => variant['available-at'] ?? []) ?? [];
  if (!['jvm', 'android-jvm'].includes(profile)) throw new Error(`Unknown library profile: ${profile}`);
  const targets = profile === 'android-jvm' ? ['jvm', 'android'] : ['jvm'];
  const expected = new Map(targets.map((target) => {
    const module = `${artifact}-${target}`;
    return [module, new URL(`../../${module}/${version}/${module}-${version}.module`, metadataUrl).href];
  }));
  if (
    !targets.every((target) => redirects.some((redirect) => redirect.module === `${artifact}-${target}`)) ||
    !redirects.every((redirect) =>
      redirect.group === group && redirect.version === version && redirect.url &&
      new URL(redirect.url, metadataUrl).href === expected.get(redirect.module),
    )
  ) {
    throw new Error(`JitPack metadata does not redirect ${version} to the ${targets.join(' and ')} artifacts on JitPack.`);
  }
}
