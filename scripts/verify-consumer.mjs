import { spawnSync } from 'node:child_process';
import { cpSync, mkdirSync, mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { basename, dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const gradleLauncher = join(dirname(fileURLToPath(import.meta.url)), '..', 'gw');

export const gradle = (...args) => {
  const {
    GITHUB_TOKEN, GH_TOKEN, MISE_GITHUB_TOKEN, MAVEN_CENTRAL_USERNAME, MAVEN_CENTRAL_PASSWORD,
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
  const result = spawnSync(gradleLauncher, args, { stdio: 'inherit', env });
  if (result.error) throw result.error;
  if (result.status !== 0) throw new Error(`Gradle failed: ${args.join(' ')}`);
};

export function publicationIdentity(version) {
  gradle(':lib:publicationIdentity', ...(version ? [`-Pversion=${version}`] : []));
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
    mkdirSync(join(project, 'gradle'), { recursive: true });
    cpSync('gradle/libs.versions.toml', join(project, 'gradle', 'libs.versions.toml'));
    const tasks = [':jvm:check'];
    const options = [];
    if (profile === 'android-jvm') {
      options.push('-PverifyAndroid');
      tasks.push(':android:compileDebugJavaWithJavac', ':android:verifyPublishedDependencies');
    }
    gradle(
      '-p', project,
      '--no-configuration-cache', '--refresh-dependencies',
      `-PverificationRepository=${repository}`, `-PlibraryGroup=${identity.group}`,
      `-PlibraryArtifact=${identity.artifact}`, `-PlibraryVersion=${identity.version}`,
      ...options, ...tasks,
    );
  } finally {
    rmSync(project, { recursive: true, force: true });
  }
}
