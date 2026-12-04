import {spawnSync} from 'node:child_process';
import {resolve, dirname, join, relative} from 'node:path';
import {realpathSync, lstatSync, readdirSync} from 'node:fs';
import {userInfo} from 'node:os';
import {canonicalPath, PRODUCTION_POLICY, validateProtectedChain, validateExecutable, validateToolInstallation} from './provision-ci-tools.mjs';
import {fileURLToPath} from 'node:url';

export function transientCentralThrottle(result) {
  const output=(result.stdout??'')+(result.stderr??'');
  return Number.isInteger(result.status) && result.status!==0 && !result.error && !result.signal
    && /(?:repo\.maven\.apache\.org|repo1\.maven\.org)/i.test(output)
    && /(?:status(?: code)?[:= ]+429|HTTP[^\n]*429|429[^\n]*Too Many Requests)/i.test(output)
    && !/checksum[^\n]*(?:fail|mismatch)|(?:401|403)[^\n]*(?:Unauthorized|Forbidden)|PKIX/i.test(output);
}
export async function resolveDependencies({run,wait,log=()=>{}}) {
  for(let attempt=0;attempt<3;attempt++) {
    const args=['-B','-ntp','-C',...(attempt?['-U']:[]),'dependency:resolve'];
    const result=run(args);
    if(result.stdout)log(result.stdout);
    if(result.stderr)log(result.stderr);
    if(result.status===0&&!result.error&&!result.signal)return;
    if(!transientCentralThrottle(result)||attempt===2)throw new Error('Maven dependency resolution failed; security scanning cannot proceed.');
    const delay=[10_000,30_000][attempt];
    log(`Maven Central HTTP 429; bounded retry ${attempt+2}/3 after ${delay/1000}s. Strict checksum validation remains enabled.\n`);
    await wait(delay);
  }
}
const installedMaven = Object.freeze({
  link:'/usr/bin/mvn', parent:'/usr/share', policy:PRODUCTION_POLICY,
});
function requireValue(ok, message) { if (!ok) throw new Error(message); }

// Only the fixed hosted-image link and root-owned distribution are trusted.
// Installation overrides are in-process test/local-verification seams, never
// CLI arguments or environment variables.
export function validateMavenInstallation(installation = installedMaven) {
  const {link, parent, policy} = installation;
  validateProtectedChain(dirname(link), policy);
  const linkInfo = lstatSync(link);
  requireValue(linkInfo.uid === policy.owner && linkInfo.isSymbolicLink(), 'Expected trusted Maven provider symlink');
  const executable = realpathSync(link);
  requireValue(/^apache-maven-3\.\d+\.\d+\/bin\/mvn$/.test(relative(parent, executable)), 'Maven executable outside trusted installation roots');
  const root = dirname(dirname(executable));
  validateProtectedChain(root, policy);
  // Maven executes boot/lib JARs and reads conf: protect the entire distribution,
  // rather than checking the shell launcher alone. No external links are allowed.
  function inspect(path) {
    const info = lstatSync(path);
    requireValue(info.uid === policy.owner, 'Unexpected Maven installation ownership');
    requireValue((info.mode & 0o022) === 0, 'Writable Maven installation entry');
    requireValue(info.isDirectory() || info.isFile(), 'Unexpected Maven installation entry type');
    if (info.isDirectory()) for (const name of readdirSync(path)) inspect(join(path, name));
  }
  inspect(root);
  validateExecutable(executable, root, policy);
  for (const name of ['boot', 'lib', 'conf']) {
    requireValue(lstatSync(join(root, name)).isDirectory(), 'Incomplete Maven distribution');
  }
  requireValue(lstatSync(join(root, 'bin/m2.conf')).isFile(), 'Missing Maven launcher configuration');
  return executable;
}

export function mavenDependencyRunner(execute = spawnSync, installation = installedMaven) {
  const executable = validateMavenInstallation(installation);
  const javaHome = installation === installedMaven ? validateToolInstallation().javaHome : installation.javaHome;
  validateExecutable(join(javaHome, 'bin/java'), javaHome, installation.javaPolicy ?? installation.policy);
  // Read the account home from passwd, never HOME or an arbitrary override.
  // This preserves setup-java's ~/.m2 cache and settings, while skipping mavenrc.
  const home = installation === installedMaven ? userInfo().homedir : installation.home;
  canonicalPath(home);
  validateProtectedChain(dirname(home), installation.homePolicy ?? installation.policy);
  const info = lstatSync(home);
  requireValue(info.isDirectory() && info.uid === process.getuid() && (info.mode & 0o022) === 0, 'Unsafe Maven account home');
  const childEnv = {HOME:home, JAVA_HOME:javaHome, PATH:'/usr/bin:/bin',
    LANG:'C.UTF-8', LC_ALL:'C.UTF-8', MAVEN_SKIP_RC:'1'};
  return args=>execute(executable,args,{
    encoding:'utf8', maxBuffer:8*1024*1024, shell:false, env:childEnv
  });
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)) {
  if(process.argv.length!==2)throw new Error('Maven resolver accepts no CLI overrides');
  await resolveDependencies({
    run:mavenDependencyRunner(),
    wait:delay=>new Promise(done=>setTimeout(done,delay)),
    log:text=>process.stdout.write(text),
  });
}
