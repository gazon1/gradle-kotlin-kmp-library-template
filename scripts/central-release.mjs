import { createHash } from 'node:crypto';
import { setTimeout } from 'node:timers/promises';
import { XMLParser } from 'fast-xml-parser';
import { gradle, publicationIdentity, verifyConsumer } from './verify-consumer.mjs';

const central = 'https://central.sonatype.com/api/v1/publisher/';
const publicRepository = 'https://repo.maven.apache.org/maven2';
const waiting = new Set(['PENDING', 'VALIDATING', 'PUBLISHING']);
const wait = () => setTimeout(15_000);

async function until(operation, done, description) {
  for (let attempt = 0; attempt < 80; attempt++) {
    const value = await operation();
    if (done(value)) return value;
    await wait();
  }
  throw new Error(`Timed out waiting for ${description}; re-run the release job to resume.`);
}

function portal(identity, gitHead, env) {
  const { group, artifact, version } = identity;
  const username = process.env.MAVEN_CENTRAL_USERNAME;
  const password = process.env.MAVEN_CENTRAL_PASSWORD;
  if (!username || !password) throw new Error('Maven Central Portal credentials are required');
  const authorization = `Bearer ${Buffer.from(`${username}:${password}`).toString('base64')}`;
  // Vanniktech names the deployment after the single Gradle project that owns the publications.
  const name = `${group}-${artifact}-${version}`;
  const pom = `${group.replaceAll('.', '/')}/${artifact}/${version}/${artifact}-${version}.pom`;
  const xml = new XMLParser({ parseTagValue: false, processEntities: false });

  async function request(path, query, method = 'GET') {
    const url = new URL(path, central);
    url.search = new URLSearchParams(query);
    const response = await fetch(url, {
      method, headers: { authorization }, redirect: method === 'POST' ? 'error' : 'follow',
      signal: AbortSignal.timeout(30_000),
    });
    if (!response.ok) throw new Error(`Central Portal ${path} returned HTTP ${response.status}`);
    return response;
  }

  return {
    deploymentName: name,
    async find() {
      const response = await request('deployments', { namespace: group, deploymentName: name });
      const { deployments, pageCount } = await response.json();
      if (!Array.isArray(deployments) || !Number.isInteger(pageCount) || pageCount > 1) {
        throw new Error(`Cannot identify a unique Central deployment for ${name}`);
      }
      const matches = deployments.filter((entry) => entry.deploymentName === name);
      if (matches.length > 1) throw new Error(`Resolve duplicate deployments for ${name} in Central Portal`);
      return matches[0];
    },
    async reserveUpload() {
      const key = createHash('sha256').update(JSON.stringify([group, artifact, version])).digest('hex');
      const ref = `refs/heads/central-upload/${version}-${key}`;
      const { GITHUB_API_URL, GITHUB_REPOSITORY, GITHUB_TOKEN } = env;
      console.log(`Recording Central upload intent for ${name} at ${ref}`);
      // Only a newly created ref authorizes an upload, across runs and commits alike.
      const response = await fetch(`${GITHUB_API_URL}/repos/${GITHUB_REPOSITORY}/git/refs`, {
        method: 'POST', redirect: 'error', signal: AbortSignal.timeout(30_000),
        headers: {
          accept: 'application/vnd.github+json', authorization: `Bearer ${GITHUB_TOKEN}`,
          'content-type': 'application/json',
        },
        body: JSON.stringify({ ref, sha: gitHead }),
      });
      if (response.status !== 201) throw new Error(`GitHub did not create ${ref} (HTTP ${response.status})`);
      const recorded = await response.json();
      if (recorded?.ref !== ref || recorded.object?.sha !== gitHead) {
        throw new Error(`GitHub returned an unexpected upload intent for ${ref}`);
      }
    },
    upload() {
      gradle(
        ':lib:publishToMavenCentral', '--no-configuration-cache', `-Pversion=${version}`, `-PreleaseCommit=${gitHead}`,
      );
    },
    async readState(id) {
      return (await (await request('status', { id }, 'POST')).json()).deploymentState;
    },
    async assertCommit(id, state) {
      const response = state === 'PUBLISHED'
        ? await findPublicPom()
        : await request(`deployment/${id}/download/${pom}`, {});
      const coordinates = xml.parse(await response.text()).project;
      if (coordinates?.scm?.tag !== gitHead || coordinates.groupId !== group ||
          coordinates.artifactId !== artifact || coordinates.version !== version) {
        throw new Error(`Central deployment ${id} does not match ${group}:${artifact}:${version} at ${gitHead}`);
      }
    },
    async promote(id) {
      await request(`deployment/${id}`, {}, 'POST');
    },
    async verify() {
      for (let attempt = 0; ; attempt++) {
        try {
          verifyConsumer(identity, publicRepository);
          return;
        } catch (error) {
          if (attempt >= 2) throw error;
          console.log('Retrying consumer resolution while Maven Central propagates the deployment.');
          await wait();
        }
      }
    },
  };

  async function findPublicPom() {
    const url = `${publicRepository}/${pom}`;
    return until(async () => {
      const response = await fetch(url, { signal: AbortSignal.timeout(30_000) });
      if (response.ok) return response;
      if (response.status !== 404) throw new Error(`Maven Central POM returned HTTP ${response.status}`);
      await response.body?.cancel();
    }, Boolean, url);
  }
}

// Observe the Portal after a write even if its response was lost.
async function reconcile(mutate, observe, diagnostic) {
  let mutationError;
  try {
    await mutate?.();
  } catch (error) {
    mutationError = error;
    console.warn(`${error.message}. Checking the outcome in Central Portal.`);
  }
  try {
    return await observe();
  } catch (error) {
    const cause = mutationError ? new AggregateError([mutationError, error]) : error;
    throw new Error(diagnostic, { cause });
  }
}

// A rerun may see an empty search index even when the original upload was accepted.
export async function stageDeployment(client, poll = until, { allowUpload = false } = {}) {
  const name = client.deploymentName ?? 'the release coordinates';
  const deployment = await client.find() ?? await reconcile(
    allowUpload ? async () => {
      await client.reserveUpload();
      await client.upload();
    } : undefined,
    () => poll(() => client.find(), Boolean, `Central deployment ${name}`),
    `Cannot reconcile Central upload for ${name}. Inspect Central Portal and follow the release recovery runbook.`,
  );
  await validatedDeployment(client, deployment, poll);
}

async function validatedDeployment(client, deployment, poll) {
  const id = deployment.deploymentId;
  const state = await poll(() => client.readState(id), (state) => !waiting.has(state), id);
  if (state !== 'VALIDATED' && state !== 'PUBLISHED') {
    throw new Error(`Central deployment ${id} is ${state}; inspect it in Central Portal`);
  }
  await client.assertCommit(id, state);
  return state;
}

export async function publishDeployment(client, poll = until, { allowPromotion = false } = {}) {
  const deployment = await reconcile(
    undefined,
    () => poll(() => client.find(), Boolean, 'the staged deployment for this tag'),
    'Cannot locate the staged Central deployment for this tag. Inspect Central Portal and follow the recovery runbook.',
  );
  const id = deployment.deploymentId;
  const state = await validatedDeployment(client, deployment, poll);
  if (state === 'VALIDATED') {
    // A published tag can outlive a promotion request whose result is still delayed.
    const published = await reconcile(
      allowPromotion ? () => client.promote(id) : undefined,
      () => poll(() => client.readState(id), (state) => state !== 'VALIDATED' && !waiting.has(state), id),
      `Cannot reconcile Central promotion for ${id}. Inspect Central Portal and follow the release recovery runbook.`,
    );
    if (published !== 'PUBLISHED') {
      throw new Error(`Central deployment ${id} ended in ${published}; inspect it in Central Portal`);
    }
    await client.assertCommit(id, published);
  }
  await client.verify();
}

function clientFor(version, gitHead, env = process.env) {
  const identity = publicationIdentity(version);
  if (identity.version !== version) throw new Error('Gradle publication version differs from the release decision');
  return portal(identity, gitHead, env);
}

export async function prepare(_config, { nextRelease, env }) {
  const { version, gitHead } = nextRelease;
  await stageDeployment(clientFor(version, gitHead, env), until, { allowUpload: env.GITHUB_RUN_ATTEMPT === '1' });
}

export async function publish(_config, { nextRelease }) {
  await publishDeployment(clientFor(nextRelease.version, nextRelease.gitHead), until, { allowPromotion: true });
}

export async function resumePublication(version, gitHead) {
  await publishDeployment(clientFor(version, gitHead));
}
