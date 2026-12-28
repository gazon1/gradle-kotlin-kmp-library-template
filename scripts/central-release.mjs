import { createCentralPublicationClient, pollCentral } from './central-publication-client.mjs';
import { publicationIdentity } from './verify-consumer.mjs';

const waiting = new Set(['PENDING', 'VALIDATING', 'PUBLISHING']);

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
export async function stageDeployment(client, poll = pollCentral, { allowUpload = false } = {}) {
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

export async function publishDeployment(client, poll = pollCentral, { allowPromotion = false } = {}) {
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
  return createCentralPublicationClient(identity, gitHead, env);
}

export async function prepare(_config, { nextRelease, env }) {
  const { version, gitHead } = nextRelease;
  await stageDeployment(clientFor(version, gitHead, env), pollCentral, { allowUpload: env.GITHUB_RUN_ATTEMPT === '1' });
}

export async function publish(_config, { nextRelease }) {
  await publishDeployment(clientFor(nextRelease.version, nextRelease.gitHead), pollCentral, { allowPromotion: true });
}

export async function resumePublication(version, gitHead) {
  await publishDeployment(clientFor(version, gitHead));
}
