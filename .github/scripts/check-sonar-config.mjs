import {resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {appendFileSync} from 'node:fs';
export function sonarAnalysisRequired(env) {
  if(env.GITHUB_EVENT_NAME==='pull_request'&&env.GITHUB_BASE_REF==='main')return true;
  if(['push','workflow_dispatch'].includes(env.GITHUB_EVENT_NAME)&&env.GITHUB_REF==='refs/heads/main')return true;
  if(['push','workflow_dispatch'].includes(env.GITHUB_EVENT_NAME)&&/^refs\/heads\/(?:feat|fix|ci)\/.+/.test(env.GITHUB_REF??''))return false;
  throw new Error('Unsupported SonarCloud workflow context; no successful analysis is claimed.');
}
export function validateSonarConfiguration(env) {
  if(env.SONAR_TRUSTED_CONTEXT!=='true')throw new Error('SonarCloud secrets are unavailable to untrusted fork code; a maintainer must analyze a reviewed trusted branch. No successful SAST result is claimed.');
  for(const key of ['SONAR_PROJECT_KEY','SONAR_ORGANIZATION'])
    if(!/^[A-Za-z0-9_.:-]{1,200}$/.test(env[key]??''))throw new Error(`Missing or invalid ${key} repository variable`);
  if(typeof env.SONAR_TOKEN!=='string'||env.SONAR_TOKEN.length<8||/[\r\n]/.test(env.SONAR_TOKEN))
    throw new Error('Missing or invalid SONAR_TOKEN secret');
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)) {
  if(process.argv[2]==='--scope') {
    const required=sonarAnalysisRequired(process.env);
    appendFileSync(process.env.GITHUB_OUTPUT,`required=${required}\n`);
    if(!required) {
      const message='SonarCloud analysis SKIPPED: standalone feature-branch analysis is unsupported by the Free plan. This is not a successful analysis or quality gate. A passing main-targeted PR analysis is required before merge and main analysis before production release.';
      console.log(message);appendFileSync(process.env.GITHUB_STEP_SUMMARY,message+'\n');
    }
  } else {
    validateSonarConfiguration(process.env);console.log('SonarCloud analysis configuration present; no token value is printed.');
  }
}
