import { accessSync, chmodSync, closeSync, constants, copyFileSync, existsSync, lstatSync, mkdirSync, mkdtempSync, openSync, readdirSync, readFileSync, realpathSync, renameSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { createHash } from 'node:crypto';
import { dirname, isAbsolute, join, normalize, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { spawnSync } from 'node:child_process';

export const TOOLS_ROOT = '/hich-ci-tools';
export const TRIVY_RELATIVE = 'trivy/0.76.2/trivy';
// Independently checked against the official immutable release asset API digest
// and trivy_0.76.2_checksums.txt. Never obtain the expected digest from the download.
export const TRIVY_ARCHIVE_SHA256 = 'bc0fc726e017b8927a62b2d3531d7a84ee01769daf5c99ed866dced54089fdbf';
export const PRODUCTION_POLICY = Object.freeze({ anchor: '/', owner: 0 });
const PROVIDER_ROOT = '/usr/lib/jvm/temurin-21-jdk-amd64';
const PROVIDER_EXTERNAL = ['/etc/java-21-temurin', '/etc/java-21-openjdk'];
export const PROVIDER_TRUSTSTORES = Object.freeze(['/etc/ssl/certs/java/cacerts', '/etc/ssl/certs/adoptium/cacerts']);
const EXECUTABLES = ['jdk-21/bin/java', 'jdk-21/bin/javac', TRIVY_RELATIVE];
function check(ok, path, condition) {
  if (!ok) throw new Error(`${path}: ${condition}`);
}
function within(root, path) {
  const suffix = relative(root, path);
  return suffix === '' || (!suffix.startsWith('..') && !isAbsolute(suffix));
}
export function canonicalPath(path) {
  check(typeof path === 'string' && (path === '/' || /^\/[A-Za-z0-9_./+\-]+$/.test(path))
    && normalize(path) === path && !path.split('/').some(p => p === '.' || p === '..'),
  String(path), 'expected a normalized absolute CI path');
  check(realpathSync(path) === path, path, 'Symbolic links are not permitted in protected CI paths');
  return path;
}
function protectedEntry(path, owner) {
  const info = lstatSync(path);
  check(info.uid === owner, path, `expected UID ${owner}, found ${info.uid}`);
  check((info.mode & 0o022) === 0, path, 'unsafe ownership or write permissions (group/other writable)');
  return info;
}
export function validateProtectedChain(path, policy = PRODUCTION_POLICY) {
  canonicalPath(path);
  const anchor = canonicalPath(policy.anchor);
  check(within(anchor, path), path, `outside trusted parent ${anchor}`);
  let current = anchor;
  check(protectedEntry(current, policy.owner).isDirectory(), current, 'expected directory');
  for (const part of relative(anchor, path).split('/').filter(Boolean)) {
    current = join(current, part);
    check(protectedEntry(current, policy.owner).isDirectory(), current, 'expected directory');
  }
  return path;
}
function digest(path) { return createHash('sha256').update(readFileSync(path)).digest('hex'); }
function requireAbsent(path) {
  try { lstatSync(path); }
  catch (error) { if (error.code === 'ENOENT') return; throw error; }
  throw new Error(`${path}: destination already exists, including symbolic links; refusing replacement`);
}
export function verifyTrivyArchive(bytes) {
  check(createHash('sha256').update(bytes).digest('hex') === TRIVY_ARCHIVE_SHA256,
    'Trivy 0.76.2 archive', 'SHA-256 does not match the independently pinned release digest');
}
export function validateExecutable(path, root, policy = PRODUCTION_POLICY) {
  canonicalPath(path);
  check(within(root, path) && path !== root, path, `outside its trusted root ${root}`);
  validateProtectedChain(dirname(path), policy);
  const info = protectedEntry(path, policy.owner);
  check(info.isFile() && info.size > 0, path, 'expected nonempty regular executable');
  check((info.mode & 0o111) !== 0, path, 'execute permission missing');
  accessSync(path, constants.X_OK);
  return path;
}
export function validateToolInstallation(root = TOOLS_ROOT, policy = PRODUCTION_POLICY) {
  validateProtectedChain(root, policy);
  const manifestPath = join(root, 'installation.json');
  check(protectedEntry(manifestPath, policy.owner).isFile(), manifestPath, 'expected regular installation manifest');
  canonicalPath(manifestPath);
  let manifest;
  try { manifest = JSON.parse(readFileSync(manifestPath, 'utf8')); }
  catch (error) { throw new Error(`${manifestPath}: invalid installation manifest: ${error.message}`); }
  check(manifest !== null && typeof manifest === 'object', manifestPath, 'expected installation manifest object');
  check(manifest.schema === 1 && manifest.javaMajor === 21 && manifest.trivyVersion === '0.76.2', manifestPath, 'unexpected tool versions');
  check(manifest.archiveSha256 === TRIVY_ARCHIVE_SHA256, manifestPath, 'unexpected Trivy release digest');
  // Check the whole JDK, including its native libraries and internal links.
  function inspect(path) {
    const info = lstatSync(path);
    if (info.isSymbolicLink()) {
      check(info.uid === policy.owner, path, 'unexpected symlink owner');
      const target = realpathSync(path);
      check(within(join(root, 'jdk-21'), target), path, 'JDK link escapes protected installation');
      protectedEntry(target, policy.owner);
      return;
    }
    protectedEntry(path, policy.owner);
    check(info.isDirectory() || info.isFile(), path, 'unexpected installation entry type');
    if (info.isDirectory()) for (const name of readdirSync(path)) inspect(join(path, name));
  }
  inspect(root);
  for (const entry of EXECUTABLES) {
    const path = validateExecutable(join(root, entry), root, policy);
    check(typeof manifest.executables?.[entry] === 'string' && digest(path) === manifest.executables[entry], path, 'executable digest changed since provisioning');
  }
  return Object.freeze({ java: join(root, 'jdk-21/bin/java'), javaHome: join(root, 'jdk-21'), trivy: join(root, TRIVY_RELATIVE) });
}
export function sealInstallation(root, policy = PRODUCTION_POLICY) {
  const executables = Object.fromEntries(EXECUTABLES.map(path => [path, digest(join(root, path))]));
  writeFileSync(join(root, 'installation.json'), JSON.stringify({ schema: 1, javaMajor: 21,
    trivyVersion: '0.76.2', archiveSha256: TRIVY_ARCHIVE_SHA256, executables }, null, 2), { flag: 'wx', mode: 0o644 });
  chmodSync(join(root, 'installation.json'), 0o644);
  return validateToolInstallation(root, policy);
}

// Only source paths are allowed to follow the provider's diagnosed symlink and
// writable tree. These inputs are trusted from the pristine hosted VM, before
// Maven/tests run. Test overrides are in-process only, never CLI/environment.
export function resolveProviderJdk(javaHome, sourceRoot = PROVIDER_ROOT, providerCache = '/opt/hostedtoolcache') {
  check(typeof javaHome === 'string' && isAbsolute(javaHome) && !javaHome.endsWith('/') && normalize(javaHome) === javaHome
    && (javaHome === sourceRoot
    || /^Java_Temurin-Hotspot_jdk\/21\.[A-Za-z0-9.+_-]+\/x64$/.test(relative(providerCache, javaHome))),
  String(javaHome), 'unexpected provider JAVA_HOME');
  canonicalPath(sourceRoot);
  check(realpathSync(javaHome) === sourceRoot, javaHome, `expected provider JDK resolving to ${sourceRoot}`);
  const releasePath = join(sourceRoot, 'release');
  check(within(sourceRoot, realpathSync(releasePath)), releasePath, 'release metadata escapes provider JDK');
  const release = readFileSync(releasePath, 'utf8');
  check(/^JAVA_VERSION="21\.[^"\r\n]+"$/m.test(release) && /^IMPLEMENTOR="Eclipse Adoptium"$/m.test(release)
    && /^OS_ARCH="(x86_64|amd64)"$/m.test(release), releasePath, 'expected Temurin Java 21 x64 release metadata');
  for (const entry of ['bin/java', 'bin/javac', 'lib/modules', 'lib/server/libjvm.so']) {
    const path = join(sourceRoot, entry);
    check(within(sourceRoot, realpathSync(path)) && lstatSync(realpathSync(path)).isFile(), path, 'missing provider JDK component or escaping link');
  }
  return sourceRoot;
}
export function copyProviderJdk(source, destination, externalRoots = PROVIDER_EXTERNAL, truststores = PROVIDER_TRUSTSTORES) {
  requireAbsent(destination);
  function copy(path, output, parents = new Set()) {
    const info = lstatSync(path);
    if (info.isSymbolicLink()) {
      const target = realpathSync(path);
      if (within(source, target)) {
        const protectedTarget = join(destination, relative(source, target));
        symlinkSync(relative(dirname(output), protectedTarget), output);
      } else if (relative(destination, output) === 'lib/security/cacerts') {
        // Only this JDK entry may import either exact provider CA-store file.
        // Never treat a truststore path as an allowed external directory root.
        check(truststores.includes(target), path, `unapproved certificate truststore destination: ${target}`);
        const store = lstatSync(target);
        check(store.isFile() && store.size > 0, target, 'expected nonempty regular certificate truststore file');
        copyFileSync(target, output, constants.COPYFILE_EXCL);
        chmodSync(output, 0o644);
      } else {
        check(externalRoots.some(root => within(root, target)), path, `unapproved external JDK link: ${target}`);
        copy(target, output, parents); // materialize approved configuration; no external destination links
      }
    } else if (info.isDirectory()) {
      const canonical = realpathSync(path);
      check(!parents.has(canonical), path, 'cyclic JDK directory link');
      mkdirSync(output, { mode: 0o755 });
      chmodSync(output, 0o755);
      const next = new Set([...parents, canonical]);
      for (const name of readdirSync(path)) copy(join(path, name), join(output, name), next);
    } else {
      check(info.isFile(), path, 'unexpected provider JDK entry type');
      copyFileSync(path, output, constants.COPYFILE_EXCL);
      chmodSync(output, info.mode & 0o111 ? 0o755 : 0o644);
    }
  }
  copy(source, destination);
}
function run(executable, args, options = {}) {
  const child = spawnSync(executable, args, { shell: false, env: { LANG: 'C.UTF-8', LC_ALL: 'C.UTF-8' }, ...options });
  if (child.error) throw child.error;
  check(child.status === 0, executable, `provisioning failed (exit ${child.status ?? child.signal}): ${child.stderr?.toString().trim() ?? ''}`);
  return child;
}
// Use the copied JVM's standard keystore/PKIX implementation; do not replace
// trust managers or change TLS/certificate-validation settings.
export function validateJavaTruststore(tools, staging) {
  const store = realpathSync(join(tools.javaHome, 'lib/security/cacerts'));
  check(within(tools.javaHome, store), store, 'certificate truststore escapes protected JDK');
  const info = lstatSync(store);
  check(info.isFile() && info.size > 0 && (info.mode & 0o022) === 0,
    store, 'expected nonempty regular certificate truststore without group/other write access');
  const source = join(staging, 'ValidateTruststore.java');
  writeFileSync(source, `
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
class ValidateTruststore {
  public static void main(String[] args) throws Exception {
    var store = KeyStore.getInstance(Path.of(args[0]).toFile(), (char[]) null);
    int certificates = 0;
    for (var aliases = store.aliases(); aliases.hasMoreElements();) {
      var alias = aliases.nextElement();
      if (store.isCertificateEntry(alias) && store.getCertificate(alias) instanceof X509Certificate) certificates++;
    }
    if (certificates == 0) throw new IllegalStateException("No trusted X.509 certificates in CA store");
    var factory = TrustManagerFactory.getInstance("PKIX");
    factory.init(store);
    boolean usable = false;
    for (var manager : factory.getTrustManagers()) {
      if (manager instanceof X509TrustManager x509 && x509.getAcceptedIssuers().length > 0) usable = true;
    }
    if (!usable) throw new IllegalStateException("CA store has no usable PKIX trust anchors");
    System.out.println("Validated " + certificates + " trusted X.509 certificates");
  }
}
`, { flag: 'wx', mode: 0o644 });
  try {
    const result = run(tools.java, [source, store], { cwd: staging, encoding: 'utf8' });
    console.log(result.stdout.trim());
  } catch (error) {
    throw new Error(`${store}: Java certificate truststore validation failed: ${error.message}`);
  } finally { rmSync(source); }
}

export function provisionTools(javaHome) {
  check(process.getuid() === 0, TOOLS_ROOT, 'provisioning must run as root');
  validateProtectedChain('/');
  requireAbsent(TOOLS_ROOT);
  const source = resolveProviderJdk(javaHome);
  const staging = mkdtempSync('/.hich-ci-tools-');
  try {
    copyProviderJdk(source, join(staging, 'jdk-21'));
    const archive = join(staging, 'trivy.tar.gz');
    run('/usr/bin/curl', ['--fail', '--silent', '--show-error', '--location', '--proto', '=https', '--tlsv1.2', '--retry', '3',
      '--output', archive, 'https://github.com/aquasecurity/trivy/releases/download/v0.76.2/trivy_0.76.2_Linux-64bit.tar.gz']);
    verifyTrivyArchive(readFileSync(archive));
    const destination = join(staging, TRIVY_RELATIVE);
    for (const path of [join(staging, 'trivy'), dirname(destination)]) {
      mkdirSync(path, { mode: 0o755 });
      chmodSync(path, 0o755);
    }
    const fd = openSync(destination, 'wx', 0o755);
    try {
      // Never extract archive paths. Only this authenticated member's bytes are
      // written to a fixed, newly created regular destination file.
      run('/usr/bin/tar', ['-xOzf', archive, '--', 'trivy'], { stdio: ['ignore', fd, 'pipe'] });
    } finally { closeSync(fd); }
    chmodSync(destination, 0o755);
    rmSync(archive);
    chmodSync(staging, 0o755);
    const tools = sealInstallation(staging);
    for (const [executable, args, expected] of [
      [tools.java, ['-version'], /(?:openjdk|java) version "21\./],
      [join(tools.javaHome, 'bin/javac'), ['-version'], /javac 21\./],
      [tools.trivy, ['--config', '', '--version'], /Version: 0\.76\.2(?:\s|$)/],
    ]) {
      const result = run(executable, args, { cwd: staging, encoding: 'utf8' });
      const output = `${result.stdout ?? ''}${result.stderr ?? ''}`;
      check(expected.test(output), executable, 'unexpected installed tool version');
      console.log(output.trim());
    }
    validateJavaTruststore(tools, staging);
    renameSync(staging, TOOLS_ROOT);
    validateToolInstallation();
    console.log(`Protected Java 21 and verified Trivy 0.76.2 installed in ${TOOLS_ROOT}`);
  } finally {
    if (existsSync(staging)) rmSync(staging, { recursive: true, force: true });
  }
}
if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  try {
    check(process.argv.length === 2, 'provision-ci-tools.mjs', 'accepts no command-line arguments');
    provisionTools(process.env.JAVA_HOME);
  } catch (error) { console.error(error.message); process.exitCode = 1; }
}
