import { execFileSync } from 'node:child_process';
import semanticRelease from 'semantic-release';
import semver from 'semver';
import { resumePublication } from './central-release.mjs';
import { appendFileSync } from 'node:fs';
import { releaseConfiguration } from '../release.config.mjs';

const git = (...args) => execFileSync('git', args, { encoding: 'utf8' }).trim();
const sha = git('rev-parse', 'HEAD');
const { GITHUB_ACTIONS, GITHUB_EVENT_NAME, GITHUB_REF, GITHUB_REPOSITORY, GITHUB_SHA, GITHUB_WORKFLOW_REF } = process.env;
if (GITHUB_ACTIONS !== 'true' || GITHUB_EVENT_NAME !== 'push' ||
    GITHUB_REF !== 'refs/heads/main' || sha !== GITHUB_SHA ||
    GITHUB_WORKFLOW_REF !== `${GITHUB_REPOSITORY}/.github/workflows/build.yml@refs/heads/main`) {
  throw new Error('Publication requires the verified main-branch CI push');
}

const mavenCentral = process.env.PUBLISH_MAVEN_CENTRAL === 'true';
let tag;
const taggedVersions = git('tag', '--points-at', sha, '--list', 'v*').split('\n')
  .filter((tag) => tag.startsWith('v') && semver.valid(tag.slice(1)))
  .map((tag) => tag.slice(1));
if (taggedVersions.length > 1) throw new Error('The release commit has multiple version tags');
if (taggedVersions.length === 1) {
  if (mavenCentral) await resumePublication(taggedVersions[0], sha);
  tag = `v${taggedVersions[0]}`;
  const release = await fetch(
    `${process.env.GITHUB_API_URL}/repos/${GITHUB_REPOSITORY}/releases/tags/${tag}`,
    { headers: { authorization: `Bearer ${process.env.GITHUB_TOKEN}` }, signal: AbortSignal.timeout(30_000) },
  );
  if (!release.ok || (await release.json()).draft) {
    throw new Error(`GitHub release for ${tag} is missing or unpublished (HTTP ${release.status}). See the recovery runbook.`);
  }
} else {
  const release = await semanticRelease(releaseConfiguration({ mavenCentral }));
  tag = release?.nextRelease?.gitTag;
}

if (tag && process.env.GITHUB_OUTPUT) {
  appendFileSync(process.env.GITHUB_OUTPUT, `tag=${tag}\n`);
}
