import { spawnSync } from 'node:child_process';
import { cpSync, mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { basename, join } from 'node:path';

export const gradle = (...args) => {
  const {
    GITHUB_TOKEN, GH_TOKEN, MAVEN_CENTRAL_USERNAME, MAVEN_CENTRAL_PASSWORD,
    ORG_GRADLE_PROJECT_mavenCentralUsername, ORG_GRADLE_PROJECT_mavenCentralPassword,
    ORG_GRADLE_PROJECT_signingInMemoryKey, ORG_GRADLE_PROJECT_signingInMemoryKeyPassword,
    ORG_GRADLE_PROJECT_signingInMemoryKeyId, ...cleanEnv
  } = process.env;
  const env = args.includes(':lib:publishToMavenCentral') ? {
    ...cleanEnv, ORG_GRADLE_PROJECT_mavenCentralUsername: MAVEN_CENTRAL_USERNAME,
    ORG_GRADLE_PROJECT_mavenCentralPassword: MAVEN_CENTRAL_PASSWORD,
    ORG_GRADLE_PROJECT_signingInMemoryKey, ORG_GRADLE_PROJECT_signingInMemoryKeyPassword,
    ORG_GRADLE_PROJECT_signingInMemoryKeyId,
  } : cleanEnv;
  const result = spawnSync('./gradlew', args, { stdio: 'inherit', env });
  if (result.error) throw result.error;
  if (result.status !== 0) throw new Error(`Gradle failed: ${args.join(' ')}`);
};

export function publicationIdentity(version, ...tasksAndOptions) {
  gradle(':lib:publicationIdentity', ...tasksAndOptions, ...(version ? [`-Pversion=${version}`] : []));
  return JSON.parse(readFileSync('lib/build/publication/identity.json', 'utf8'));
}

export function verifyConsumer(
  identity, repository, profile = readFileSync('gradle/library-profile.txt', 'utf8').trim(),
) {
  const project = mkdtempSync(join(tmpdir(), 'library-consumer-'));
  try {
    cpSync('verification/consumer', project, {
      recursive: true,
      filter: (source) => !['build', '.gradle', '.kotlin'].includes(basename(source)),
    });
    cpSync('gradle/libs.versions.toml', join(project, 'libs.versions.toml'));
    const tasks = [':verifyPublishedLibrary'];
    if (profile === 'android-jvm') tasks.push(':android:verifyPublishedLibrary');
    gradle(
      '-p', project,
      '--no-configuration-cache', '--refresh-dependencies',
      `-PlibraryRepository=${repository}`, `-PlibraryGroup=${identity.group}`,
      `-PlibraryArtifact=${identity.artifact}`, `-PlibraryVersion=${identity.version}`,
      `-PlibraryProfile=${profile}`, ...tasks,
    );
  } finally {
    rmSync(project, { recursive: true, force: true });
  }
}
