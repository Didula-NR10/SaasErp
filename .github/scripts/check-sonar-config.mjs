import {resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
export function validateSonarConfiguration(env) {
  if(env.SONAR_TRUSTED_CONTEXT!=='true')throw new Error('SonarCloud secrets are unavailable to untrusted fork code; a maintainer must analyze a reviewed trusted branch. No successful SAST result is claimed.');
  for(const key of ['SONAR_PROJECT_KEY','SONAR_ORGANIZATION'])
    if(!/^[A-Za-z0-9_.:-]{1,200}$/.test(env[key]??''))throw new Error(`Missing or invalid ${key} repository variable`);
  if(typeof env.SONAR_TOKEN!=='string'||env.SONAR_TOKEN.length<8||/[\r\n]/.test(env.SONAR_TOKEN))
    throw new Error('Missing or invalid SONAR_TOKEN secret');
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)) {
  validateSonarConfiguration(process.env);console.log('SonarCloud analysis configuration present; no token value is printed.');
}
