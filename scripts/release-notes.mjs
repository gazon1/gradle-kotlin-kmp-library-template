import { appendFileSync } from 'node:fs';

export function prepare(_config, { env, nextRelease: { gitTag, notes } }) {
  if (env.GITHUB_STEP_SUMMARY) {
    appendFileSync(env.GITHUB_STEP_SUMMARY, `## ${gitTag}\n\n${notes}\n`);
  }
}
