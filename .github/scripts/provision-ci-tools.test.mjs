import test, { after } from 'node:test';
import assert from 'node:assert/strict';
import { chmodSync, existsSync, lstatSync, mkdirSync, mkdtempSync, readFileSync, readlinkSync, realpathSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { tmpdir } from 'node:os';
import { canonicalPath, copyProviderJdk, resolveProviderJdk, sealInstallation, TOOLS_ROOT, TRIVY_ARCHIVE_SHA256, TRIVY_RELATIVE, validateProtectedChain, validateToolInstallation, verifyTrivyArchive } from './provision-ci-tools.mjs';
const root = mkdtempSync(join(tmpdir(), 'ci-tools-test-'));
after(() => rmSync(root, { recursive: true, force: true }));
function layout() {
  const work = mkdtempSync(join(root, 'case-'));
  const source = join(work, 'usr/lib/jvm/temurin-21-jdk-amd64');
  const providerCache = join(work, 'opt/hostedtoolcache');
  const alias = join(providerCache, 'Java_Temurin-Hotspot_jdk/21.0.13-2/x64');
  const parent = join(work, 'usr/share'), destination = join(parent, 'hich-ci-tools');
  for (const path of [join(source, 'bin'), join(source, 'lib/server'), join(providerCache, 'Java_Temurin-Hotspot_jdk/21.0.13-2'), parent]) mkdirSync(path, { recursive: true });
  for (const path of ['bin/java', 'bin/javac', 'lib/modules', 'lib/server/libjvm.so']) writeFileSync(join(source, path), `provider ${path}`, { mode: 0o777 });
  writeFileSync(join(source, 'release'), 'JAVA_VERSION="21.0.13"\nIMPLEMENTOR="Eclipse Adoptium"\nOS_ARCH="x86_64"\n');
  symlinkSync(source, alias);
  // Match the diagnosed provider layout; none of these modes are globally changed.
  for (const path of [join(work, 'opt'), providerCache, join(providerCache, 'Java_Temurin-Hotspot_jdk'), join(providerCache, 'Java_Temurin-Hotspot_jdk/21.0.13-2'), source, join(source, 'bin')]) chmodSync(path, 0o777);
  const policy = { anchor: parent, owner: process.getuid() };
  return { work, source, providerCache, alias, parent, destination, policy };
}
function installFixture(f) {
  resolveProviderJdk(f.alias, f.source, f.providerCache);
  validateProtectedChain(f.parent, f.policy);
  mkdirSync(f.destination, { mode: 0o755 });
  copyProviderJdk(f.source, join(f.destination, 'jdk-21'));
  const trivy = join(f.destination, TRIVY_RELATIVE);
  mkdirSync(join(f.destination, 'trivy/0.76.2'), { recursive: true });
  writeFileSync(trivy, 'verified binary fixture', { mode: 0o755 });
  return sealInstallation(f.destination, f.policy);
}
test('production validation traverses the real root-owned Ubuntu parent chain without modifying it', () => {
  assert.equal(canonicalPath('/'), '/');
  assert.equal(validateProtectedChain('/usr/share'), '/usr/share');
});
test('diagnosed Java provider symlink and mode-777 source are copied into a protected complete JDK', () => {
  const f = layout(), tools = installFixture(f);
  assert.equal(realpathSync(f.alias), f.source);
  assert.equal(tools.java, join(f.destination, 'jdk-21/bin/java'));
  for (const path of ['bin/java', 'bin/javac', 'lib/modules', 'lib/server/libjvm.so', 'release']) {
    assert.deepEqual(readFileSync(join(f.destination, 'jdk-21', path)), readFileSync(join(f.source, path)));
    assert.equal(lstatSync(join(f.destination, 'jdk-21', path)).mode & 0o022, 0);
  }
  assert.equal(lstatSync(f.source).mode & 0o777, 0o777);
  assert.equal(lstatSync(f.providerCache).mode & 0o777, 0o777);
});
test('copied JDK permissions are normalized even with a restrictive provisioning umask', () => {
  const f = layout(), previous = process.umask(0o077);
  try {
    const destination = join(f.parent, 'jdk-copy');
    copyProviderJdk(f.source, destination);
    assert.equal(lstatSync(destination).mode & 0o777, 0o755);
    assert.equal(lstatSync(join(destination, 'bin')).mode & 0o777, 0o755);
    assert.equal(lstatSync(join(destination, 'bin/java')).mode & 0o777, 0o755);
    assert.equal(lstatSync(join(destination, 'release')).mode & 0o777, 0o644);
  } finally { process.umask(previous); }
});
test('unexpected provider link target, distribution and Java version are rejected', () => {
  const f = layout(), other = join(f.work, 'unexpected-jdk'); mkdirSync(other);
  for (const path of [`${f.alias}/`, `${f.providerCache}/../hostedtoolcache/Java_Temurin-Hotspot_jdk/21.0.13-2/x64`]) {
    assert.throws(() => resolveProviderJdk(path, f.source, f.providerCache), /unexpected provider JAVA_HOME/);
  }
  rmSync(f.alias); symlinkSync(other, f.alias);
  assert.throws(() => resolveProviderJdk(f.alias, f.source, f.providerCache), /expected provider JDK resolving/);
  assert.throws(() => resolveProviderJdk(other, f.source, f.providerCache), /unexpected provider JAVA_HOME/);
  for (const release of ['JAVA_VERSION="22.0.1"', 'JAVA_VERSION="21.0.13"\nIMPLEMENTOR="untrusted"\nOS_ARCH="x86_64"']) {
    writeFileSync(join(f.source, 'release'), release);
    assert.throws(() => resolveProviderJdk(f.source, f.source), /Temurin Java 21 x64/);
  }
});
test('internal JDK links remain contained after copy, including absolute provider links', () => {
  const f = layout();
  symlinkSync('server/libjvm.so', join(f.source, 'lib/relative.so'));
  symlinkSync(join(f.source, 'lib/modules'), join(f.source, 'lib/absolute.modules'));
  installFixture(f);
  for (const name of ['lib/relative.so', 'lib/absolute.modules']) {
    const path = join(f.destination, 'jdk-21', name);
    assert.ok(lstatSync(path).isSymbolicLink());
    assert.ok(!readlinkSync(path).startsWith('/'));
    assert.ok(realpathSync(path).startsWith(`${f.destination}/jdk-21/`));
  }
});
test('approved external JDK configuration is materialized; unapproved external links fail', () => {
  const f = layout(), config = join(f.work, 'etc/java-21-temurin'); mkdirSync(config, { recursive: true });
  writeFileSync(join(config, 'security.properties'), 'provider security configuration');
  symlinkSync(config, join(f.source, 'conf'));
  const copy = join(f.parent, 'copy');
  copyProviderJdk(f.source, copy, [config]);
  assert.ok(lstatSync(join(copy, 'conf')).isDirectory());
  assert.equal(readFileSync(join(copy, 'conf/security.properties'), 'utf8'), 'provider security configuration');
  assert.throws(() => copyProviderJdk(f.source, join(f.parent, 'rejected'), []), /unapproved external JDK link/);
});
test('malicious or dangling symlink destinations are rejected without writing outside the installation', () => {
  for (const dangling of [false, true]) {
    const f = layout(), outside = join(f.work, 'outside');
    if (!dangling) mkdirSync(outside);
    symlinkSync(outside, f.destination);
    assert.throws(() => copyProviderJdk(f.source, f.destination));
    assert.ok(!existsSync(join(outside, 'bin/java')));
    assert.throws(() => validateProtectedChain(f.destination, f.policy));
  }
});
test('protected roots, ancestors and executable directories reject writable permissions', () => {
  for (const choose of [f => f.parent, f => f.destination, f => join(f.destination, 'jdk-21/bin'), f => join(f.destination, 'trivy/0.76.2')]) {
    const f = layout(); installFixture(f); const path = choose(f); chmodSync(path, 0o777);
    assert.throws(() => validateToolInstallation(f.destination, f.policy), error => error.message.includes(path) && /writable/.test(error.message));
  }
});
test('protected executables reject symlink escapes and content substitution', () => {
  for (const entry of ['jdk-21/bin/java', TRIVY_RELATIVE]) {
    const f = layout(); installFixture(f); const path = join(f.destination, entry);
    writeFileSync(path, 'substituted executable');
    assert.throws(() => validateToolInstallation(f.destination, f.policy), /executable digest changed/);
    rmSync(path); symlinkSync(join(f.source, 'bin/java'), path);
    assert.throws(() => validateToolInstallation(f.destination, f.policy));
  }
});
test('production requires root ownership throughout the protected destination ancestry', () => {
  const f = layout(); installFixture(f);
  if (process.getuid() !== 0) assert.throws(() => validateToolInstallation(f.destination, { anchor: f.parent, owner: 0 }), /expected UID 0/);
  assert.equal(TOOLS_ROOT, '/usr/share/hich-ci-tools');
});
test('installation manifest errors identify the exact path and failed condition', () => {
  const f = layout(); installFixture(f);
  const path = join(f.destination, 'installation.json');
  for (const value of ['{malformed', 'null']) {
    writeFileSync(path, value);
    assert.throws(() => validateToolInstallation(f.destination, f.policy),
      error => error.message.includes(path) && /manifest/.test(error.message));
  }
});
test('Trivy archive integrity is pinned independently; wrong or modified downloads are rejected', () => {
  assert.equal(TRIVY_ARCHIVE_SHA256, 'bc0fc726e017b8927a62b2d3531d7a84ee01769daf5c99ed866dced54089fdbf');
  for (const bytes of [Buffer.alloc(0), Buffer.from('tampered download'), Buffer.from('trivy release checksum response')]) {
    assert.throws(() => verifyTrivyArchive(bytes), /independently pinned release digest/);
  }
});
