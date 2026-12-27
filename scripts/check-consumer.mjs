import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { publicationIdentity, verifyConsumer } from './verify-consumer.mjs';

const repository = mkdtempSync(join(tmpdir(), 'library-staging-'));
try {
  const identity = publicationIdentity(
    undefined, ':lib:publishAllPublicationsToVerificationRepository', `-PstagingRepository=${repository}`,
  );
  verifyConsumer(identity, repository);
} finally {
  rmSync(repository, { recursive: true, force: true });
}
