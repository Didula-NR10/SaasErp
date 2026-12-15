import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, mkdirSync, writeFileSync, readFileSync, readdirSync, rmSync, symlinkSync, realpathSync, chmodSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { spawnSync } from 'node:child_process';
import { deflateRawSync } from 'node:zlib';
import { SCAN_FLAGS, createScanContext, scanBootJar, validateExecutable, validateInventory } from './scan-boot-jar.mjs';
import { sealInstallation, TRIVY_RELATIVE } from './provision-ci-tools.mjs';

const root = mkdtempSync(join(tmpdir(), 'security-ci-test-'));
const classes = join(root, 'helper-classes');
const extractor = resolve('.github/scripts/PrepareBootScan.java');
const testJdk = realpathSync(process.env.JAVA_HOME);
const testJava = join(testJdk, 'bin', 'java');
const testJavac = join(testJdk, 'bin', 'javac');
const launcher = 'org/springframework/boot/loader/launch/JarLauncher.class';
const application = 'BOOT-INF/classes/com/saaserp/erp/ErpApplication.class';
const libA = 'BOOT-INF/lib/alpha-1.0.jar', libB = 'BOOT-INF/lib/beta-2.0.jar';
const classBytes = Buffer.from('cafebabe00000041', 'hex');
const manifest = 'Manifest-Version: 1.0\r\nMain-Class: org.springframework.boot.loader.launch.JarLauncher\r\nStart-Class: com.saaserp.erp.ErpApplication\r\n\r\n';

// Tiny synthetic ZIP fixture writer; production extraction uses JDK ZipFile.
function crc32(bytes) {
  let crc = 0xffffffff;
  for (const byte of bytes) {
    crc ^= byte;
    for (let i = 0; i < 8; i++) crc = (crc >>> 1) ^ ((crc & 1) ? 0xedb88320 : 0);
  }
  return (crc ^ 0xffffffff) >>> 0;
}
function zip(entries) {
  const local = [], central = [];
  let offset = 0;
  for (const [name, value, method = 0] of entries) {
    const data = Buffer.isBuffer(value) ? value : Buffer.from(value);
    const packed = method === 8 ? deflateRawSync(data) : data;
    const path = Buffer.from(name), header = Buffer.alloc(30), directory = Buffer.alloc(46);
    header.writeUInt32LE(0x04034b50); header.writeUInt16LE(20, 4); header.writeUInt16LE(method, 8);
    header.writeUInt32LE(crc32(data), 14); header.writeUInt32LE(packed.length, 18);
    header.writeUInt32LE(data.length, 22); header.writeUInt16LE(path.length, 26);
    directory.writeUInt32LE(0x02014b50); directory.writeUInt16LE(20, 4); directory.writeUInt16LE(20, 6);
    directory.writeUInt16LE(method, 10); directory.writeUInt32LE(crc32(data), 16);
    directory.writeUInt32LE(packed.length, 20); directory.writeUInt32LE(data.length, 24);
    directory.writeUInt16LE(path.length, 28); directory.writeUInt32LE(offset, 42);
    local.push(header, path, packed); central.push(directory, path);
    offset += header.length + path.length + packed.length;
  }
  const directory = Buffer.concat(central), end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50); end.writeUInt16LE(entries.length, 8); end.writeUInt16LE(entries.length, 10);
  end.writeUInt32LE(directory.length, 12); end.writeUInt32LE(offset, 16);
  return Buffer.concat([...local, directory, end]);
}
const dependency = zip([['META-INF/MANIFEST.MF', 'Manifest-Version: 1.0\r\n\r\n']]);
function bootEntries() {
  return [['META-INF/MANIFEST.MF', manifest, 8], [launcher, classBytes, 8], [application, classBytes, 8],
    ['BOOT-INF/lib/', ''], [libA, dependency], [libB, dependency, 8]];
}
function fixture(entries = bootEntries()) {
  const work = mkdtempSync(join(root, 'case-')), repo = join(work, 'work', 'project', 'project');
  const target = join(repo, 'Backend', 'target'), runnerTemp = join(work, 'work', '_temp');
  const cache = join(runnerTemp, 'trivy-cache'), toolsRoot = join(work, 'protected', 'hich-ci-tools');
  const javaHome = join(toolsRoot, 'jdk-21');
  const java = join(javaHome, 'bin', 'java'), trivy = join(toolsRoot, TRIVY_RELATIVE);
  const toolPolicy = { anchor: work, owner: process.getuid() };
  for (const dir of [target, cache, join(repo, '.github', 'scripts'), join(javaHome, 'bin'), join(toolsRoot, 'trivy', '0.76.2')]) {
    mkdirSync(dir, { recursive: true });
  }
  writeFileSync(join(repo, '.github', 'scripts', 'PrepareBootScan.java'), readFileSync(extractor));
  for (const file of [java, join(javaHome, 'bin', 'javac'), trivy]) writeFileSync(file, 'fixture executable; never executed', { mode: 0o755 });
  sealInstallation(toolsRoot, toolPolicy);
  const jar = join(target, 'erp.jar');
  writeFileSync(jar, zip(entries));
  return { work, repo, runnerTemp, cache, toolsRoot, toolPolicy, javaHome, java, trivy, target, jar,
    scan: join(work, 'scan'), inventory: join(work, 'expected.txt') };
}
function prepare(f) {
  return spawnSync(testJava, ['-cp', classes, 'PrepareBootScan', f.target, f.scan, f.inventory], { encoding: 'utf8' });
}
function pkg(path, group, name, version) {
  return { FilePath: path, Name: `${group}:${name}`, Version: version,
    Identifier: { PURL: `pkg:maven/${group}/${name}@${encodeURIComponent(version)}` } };
}
function complete() {
  return { SchemaVersion: 2, Results: [{ Target: 'Java', Class: 'lang-pkgs', Type: 'jar',
    Packages: [pkg(libA, 'org.example', 'alpha', '1.0'), pkg(libB, 'org.example', 'beta', '2.0')] }] };
}

before(() => {
  mkdirSync(classes);
  const compiled = spawnSync(testJavac, ['-d', classes, extractor], { encoding: 'utf8' });
  assert.equal(compiled.status, 0, compiled.stderr);
});
after(() => rmSync(root, { recursive: true, force: true }));

test('complete Java inventory uses exact package archive paths even with aggregate Java Target', () => {
  assert.equal(validateInventory([libA, libB], complete()), false);
});
test('missing dependency inventory fails', () => {
  const report = complete(); report.Results[0].Packages.pop();
  assert.throws(() => validateInventory([libA, libB], report), /beta-2.0.jar/);
});
test('empty reports and malformed JSON structures fail closed', () => {
  for (const report of [null, [], {}, { Results: [] }, { SchemaVersion: 2, Results: null },
    { SchemaVersion: 2, Results: [] }, { SchemaVersion: 2, Results: [null] },
    { SchemaVersion: 3, Results: complete().Results }]) {
    assert.throws(() => validateInventory([libA, libB], report));
  }
  const report = complete(); report.Results[0].Packages = {};
  assert.throws(() => validateInventory([libA, libB], report), /package list/);
});
test('missing and mismatched Maven identities fail', () => {
  for (const mutate of [p => delete p.Name, p => p.Name = 'alpha', p => p.Version = '', p => p.Version = 'unknown',
    p => delete p.Identifier, p => p.Identifier.PURL = 'pkg:npm/alpha@1.0',
    p => p.Identifier.PURL = 'pkg:maven/org.example/alpha',
    p => p.Identifier.PURL = 'pkg:maven/org.example/alpha@9.9',
    p => p.Identifier.PURL = 'pkg:maven/org.other/alpha@1.0']) {
    const report = complete(); mutate(report.Results[0].Packages[0]);
    assert.throws(() => validateInventory([libA, libB], report));
  }
});
test('malformed vulnerability structures fail closed', () => {
  for (const findings of [{}, [null], [{}], [{ VulnerabilityID: 'CVE-2099-0001', Severity: 'HIGH ' }]]) {
    const report = complete(); report.Results[0].Vulnerabilities = findings;
    assert.throws(() => validateInventory([libA, libB], report), /Malformed vulnerability/);
  }
});
test('filename, substring, result Target and nested archive substitutes cannot satisfy coverage', () => {
  for (const path of ['alpha-1.0.jar', `elsewhere/${libA}`, `/tmp/${libA}`, `${libA}/nested.jar`, undefined]) {
    const report = complete(); report.Results[0].Target = libA; report.Results[0].Packages[0].FilePath = path;
    assert.throws(() => validateInventory([libA, libB], report));
  }
});
test('a complete report still blocks HIGH/CRITICAL including unfixed findings', () => {
  for (const severity of ['HIGH', 'CRITICAL']) {
    const report = complete();
    report.Results[0].Vulnerabilities = [{ VulnerabilityID: 'CVE-2099-0001', Severity: severity,
      PkgName: 'org.example:alpha', InstalledVersion: '1.0', FixedVersion: '' }];
    assert.equal(validateInventory([libA, libB], report), true);
  }
});
test('extracts the actual stored and deflated nested JAR bytes, with compiled Boot classes', () => {
  const f = fixture(), result = prepare(f);
  assert.equal(result.status, 0, result.stderr);
  assert.deepEqual(readFileSync(join(f.scan, libA)), dependency);
  assert.deepEqual(readFileSync(join(f.scan, libB)), dependency);
  assert.equal(readFileSync(f.inventory, 'utf8'), `${libA}\n${libB}\n`);
  assert.deepEqual(readdirSync(join(f.scan, 'BOOT-INF')), ['lib']);
});
test('requires one executable application JAR, classes and nonempty libraries', () => {
  for (const entries of [bootEntries().filter(([name]) => name !== application),
    bootEntries().filter(([name]) => name !== launcher),
    bootEntries().filter(([name]) => !name.startsWith('BOOT-INF/lib')),
    bootEntries().map(e => e[0] === 'META-INF/MANIFEST.MF' ? [e[0], 'Manifest-Version: 1.0\r\n\r\n'] : e)]) {
    const result = prepare(fixture(entries)); assert.notEqual(result.status, 0, result.stdout);
  }
  const f = fixture(); writeFileSync(join(f.target, 'another.jar'), zip(bootEntries()));
  assert.notEqual(prepare(f).status, 0);
  rmSync(f.jar); rmSync(join(f.target, 'another.jar'));
  assert.notEqual(prepare(f).status, 0);
});
test('rejects duplicate, traversal, absolute, ambiguous and unexpected archive entries', () => {
  for (const [name, bytes] of [[libA, dependency], ['../escape.jar', dependency], ['/escape.jar', dependency],
    ['BOOT-INF/lib/../escape.jar', dependency], ['BOOT-INF/lib/nested/escape.jar', dependency],
    ['BOOT-INF/lib/policy.txt', 'unexpected'], ['BOOT-INF/lib/link.jar', '../outside.jar'],
    ['BOOT-INF/lib/alpha\\escape.jar', dependency], ['BOOT-INF//lib/odd.jar', dependency],
    ['BOOT-INF/lib/empty.jar', Buffer.alloc(0)], ['BOOT-INF/lib', 'file']]) {
    const result = prepare(fixture([...bootEntries(), [name, bytes]]));
    assert.notEqual(result.status, 0, name);
  }
});
test('rejects preexisting destinations and symlink application artifacts', () => {
  const f = fixture(); mkdirSync(f.scan);
  assert.notEqual(prepare(f).status, 0);
  const other = fixture(); rmSync(other.jar); symlinkSync(f.jar, other.jar);
  assert.notEqual(prepare(other).status, 0);
});

function contextFor(f, overrides = {}) {
  return createScanContext(f.repo, { RUNNER_TEMP: f.runnerTemp, TRIVY_CACHE_DIR: f.cache,
    JAVA_HOME: f.javaHome, ...overrides }, { root: f.toolsRoot, policy: f.toolPolicy });
}

function runMockScan(report, scannerStatus, options = {}) {
  const f = fixture(), context = contextFor(f, options.ci);
  const calls = [];
  const status = scanBootJar(context, (executable, args, processOptions) => {
    // Snapshot the boundary before Node coverage instrumentation mutates spawn options.
    calls.push({ executable, args, processOptions: { ...processOptions, env: { ...processOptions.env } } });
    if (calls.length === 1) {
      assert.equal(executable, f.java);
      // Execute the real CI extractor, compiled once for the test suite; no PATH
      // wrappers or production environment overrides are needed to mock Trivy.
      return spawnSync(testJava, ['-cp', classes, 'PrepareBootScan', ...args.slice(1)], {
        ...processOptions, stdio: 'pipe', encoding: 'utf8',
      });
    }
    assert.equal(executable, '/hich-ci-tools/trivy/0.76.2/trivy');
    if (!options.noReport) writeFileSync(args[args.indexOf('--output') + 1], report);
    return { status: scannerStatus, signal: options.signal ?? null };
  });
  return { status, args: calls[1].args, calls, fixture: f };
}

test('pipeline uses rootfs rather than fs for extracted JARs with library vulnerability scanning', () => {
  const result = runMockScan(JSON.stringify(complete()), 0);
  assert.equal(result.status, 0, result.stderr);
  assert.equal(result.args[0], 'rootfs');
  assert.ok(!result.args.includes('fs'));
  assert.deepEqual(result.args.slice(0, -3), SCAN_FLAGS);
  for (const [flag, value] of [['--config', ''], ['--ignorefile', ''], ['--scanners', 'vuln'],
    ['--pkg-types', 'library'], ['--severity', 'HIGH,CRITICAL'], ['--exit-code', '1'], ['--format', 'json']]) {
    assert.equal(result.args[result.args.indexOf(flag) + 1], value, flag);
  }
  assert.ok(result.args.includes('--ignore-unfixed=false'));
  assert.ok(result.args.includes('--list-all-pkgs'));
  assert.equal(result.args.at(-3), '--output');
  assert.deepEqual(readFileSync(join(result.args.at(-1), libA)), dependency);
});
test('pipeline rejects missing, empty, malformed and incomplete reports even on scanner exit zero', () => {
  const missing = complete(); missing.Results[0].Packages.pop();
  for (const report of ['', '{bad json', '{}', JSON.stringify({ SchemaVersion: 2, Results: [] }), JSON.stringify(missing)]) {
    const result = runMockScan(report, 0);
    assert.equal(result.status, 1, result.stdout);
  }
  assert.equal(runMockScan('', 0, { noReport: true }).status, 1);
});
test('scanner vulnerability and operational failure exit codes survive inventory validation failures', () => {
  for (const status of [1, 2, 17]) {
    assert.equal(runMockScan(JSON.stringify(complete()), status).status, status);
    assert.equal(runMockScan('{malformed', status).status, status);
    assert.equal(runMockScan('', status, { noReport: true }).status, status);
  }
});
test('pipeline also rejects a HIGH finding if the scanner incorrectly exits zero', () => {
  const report = complete(); report.Results[0].Vulnerabilities = [{ VulnerabilityID: 'CVE-2099-0001', Severity: 'HIGH' }];
  assert.equal(runMockScan(JSON.stringify(report), 0).status, 1);
});
test('production entrypoint rejects every unexpected CLI argument before invoking tools', () => {
  for (const args of [['../../outside'], ['/tmp'], ['--target=/tmp'], ['--config', '/tmp/override']]) {
    const result = spawnSync(process.execPath, [resolve('.github/scripts/scan-boot-jar.mjs'), ...args], {
      encoding: 'utf8', env: {},
    });
    assert.equal(result.status, 1);
    assert.match(result.stderr, /accepts no command-line arguments/);
  }
});
test('target and extractor are derived from the repository rather than the current directory or CI overrides', () => {
  const f = fixture();
  const context = contextFor(f, { GITHUB_WORKSPACE: '/tmp/other-repository', TARGET_DIRECTORY: '/tmp' });
  assert.equal(context.target, join(f.repo, 'Backend', 'target'));
  assert.equal(context.extractor, join(f.repo, '.github', 'scripts', 'PrepareBootScan.java'));
  assert.equal(context.java, join(f.javaHome, 'bin', 'java'));
});
test('unexpected, relative, traversal and option-like CI paths are rejected', () => {
  const f = fixture();
  for (const path of ['/tmp', '../outside', `${f.runnerTemp}/../_temp`, `${f.runnerTemp}//`, '--output=/tmp',
    `${f.runnerTemp}\n`, `${f.runnerTemp};echo-unsafe`, '']) {
    assert.throws(() => contextFor(f, { RUNNER_TEMP: path }));
    assert.throws(() => contextFor(f, { TRIVY_CACHE_DIR: path }));
    assert.equal(contextFor(f, { JAVA_HOME: path }).java, f.java); // ignored, never executable configuration
  }
});
test('symlink escapes in backend target, extractor, runner temp and cache are rejected', () => {
  for (const key of ['target', 'runnerTemp', 'cache']) {
    const f = fixture(), outside = join(f.work, 'outside'); mkdirSync(outside);
    rmSync(f[key], { recursive: true }); symlinkSync(outside, f[key]);
    assert.throws(() => contextFor(f), /Symbolic links/);
  }
  const f = fixture(), file = join(f.repo, '.github', 'scripts', 'PrepareBootScan.java');
  rmSync(file); symlinkSync(extractor, file);
  assert.throws(() => contextFor(f), /Symbolic links/);
});
test('invalid directory types and writable CI configuration directories are rejected', () => {
  for (const key of ['target', 'runnerTemp', 'cache', 'javaHome']) {
    const f = fixture(); rmSync(f[key], { recursive: true }); writeFileSync(f[key], 'not a directory');
    assert.throws(() => contextFor(f));
  }
  for (const key of ['runnerTemp', 'cache', 'javaHome']) {
    const f = fixture(); chmodSync(f[key], 0o777);
    assert.throws(() => contextFor(f), /unsafe ownership or write permissions/);
  }
});
test('Java uses the fixed protected installation and ignores provider or arbitrary JAVA_HOME overrides', () => {
  const f = fixture();
  assert.equal(contextFor(f, { JAVA_HOME: testJdk }).java, f.java);
  assert.equal(contextFor(f, { JAVA_HOME: '/opt/hostedtoolcache/Java_Temurin-Hotspot_jdk/21.0.13-2/x64' }).java, f.java);
  rmSync(f.javaHome, { recursive: true }); symlinkSync(testJdk, f.javaHome);
  assert.throws(() => contextFor(f), /escapes protected installation|Symbolic links/);
});
test('Java and Trivy validation rejects nonexecutables, empty files, directories and symlinks', () => {
  for (const key of ['java', 'trivy']) {
    for (const mutation of ['not-executable', 'empty', 'directory', 'symlink', 'writable']) {
      const f = fixture(), path = f[key];
      if (mutation === 'not-executable') chmodSync(path, 0o644);
      if (mutation === 'empty') writeFileSync(path, '');
      if (mutation === 'directory') { rmSync(path); mkdirSync(path); }
      if (mutation === 'symlink') { rmSync(path); symlinkSync(testJava, path); }
      if (mutation === 'writable') chmodSync(path, 0o777);
      assert.throws(() => contextFor(f), `${key}: ${mutation}`);
    }
  }
  const f = fixture();
  assert.throws(() => validateExecutable(testJava, f.javaHome), /outside its trusted root/);
});
test('child execution uses absolute executables, argument arrays and a restricted environment with the real DB cache', () => {
  const result = runMockScan(JSON.stringify(complete()), 0, { ci: {
    PATH: '/attacker/bin', LD_PRELOAD: '/tmp/untrusted.so', NODE_OPTIONS: '--inspect',
    JAVA_TOOL_OPTIONS: '-javaagent:/tmp/agent.jar', TRIVY_SKIP_FILES: '*', TRIVY_EXIT_CODE: '0',
  } });
  assert.equal(result.status, 0);
  const [java, trivy] = result.calls;
  assert.equal(java.executable, result.fixture.java);
  assert.equal(trivy.executable, '/hich-ci-tools/trivy/0.76.2/trivy');
  assert.equal(trivy.processOptions.env.TRIVY_CACHE_DIR, result.fixture.cache);
  for (const call of result.calls) {
    assert.ok(Array.isArray(call.args)); assert.equal(call.processOptions.shell, false);
    assert.equal(call.processOptions.cwd, result.fixture.repo);
    assert.deepEqual(Object.keys(call.processOptions.env).sort(),
      ['HOME', 'TMPDIR', 'LANG', 'LC_ALL', call === java ? 'JAVA_HOME' : 'TRIVY_CACHE_DIR'].sort());
    assert.ok(call.processOptions.env.HOME.startsWith(`${result.fixture.runnerTemp}/trivy-backend-`));
    assert.ok(call.processOptions.env.TMPDIR.startsWith(`${result.fixture.runnerTemp}/trivy-backend-`));
  }
});
test('signal termination and extractor failures remain failures and cannot reach a success path', () => {
  assert.equal(runMockScan(JSON.stringify(complete()), null, { signal: 'SIGTERM' }).status, 143);
  const f = fixture(); let calls = 0;
  assert.equal(scanBootJar(contextFor(f), () => { calls++; return { status: 9 }; }), 9);
  assert.equal(calls, 1);
  assert.throws(() => scanBootJar(contextFor(f), () => ({ error: new Error('executable unavailable') })),
    /executable unavailable/);
});

test('all protected tools ancestors and executable parent directories must remain nonwritable', () => {
  for (const path of [f => join(f.work, 'protected'), f => f.toolsRoot,
    f => join(f.javaHome, 'bin'), f => join(f.toolsRoot, 'trivy'), f => join(f.toolsRoot, 'trivy', '0.76.2')]) {
    const f = fixture(); chmodSync(path(f), 0o777);
    assert.throws(() => contextFor(f), /unsafe ownership or write permissions/);
  }
});
test('an executable cannot be substituted even when its ownership and executable mode still match', () => {
  for (const key of ['java', 'trivy']) {
    const f = fixture(); writeFileSync(f[key], 'substituted binary bytes');
    assert.throws(() => contextFor(f), /executable digest changed since provisioning/);
  }
});
test('all 114 embedded dependencies must be identified, including the final archive', () => {
  const paths = Array.from({ length: 114 }, (_, i) => `BOOT-INF/lib/dependency-${i}-1.0.jar`);
  const report = { SchemaVersion: 2, Results: [{ Target: 'Java', Class: 'lang-pkgs', Type: 'jar',
    Packages: paths.map((path, i) => pkg(path, 'org.example', `dependency-${i}`, '1.0')) }] };
  assert.equal(validateInventory(paths, report), false);
  report.Results[0].Packages.pop();
  assert.throws(() => validateInventory(paths, report), /dependency-113-1.0.jar/);
});
test('analysis configuration classifies tests, imports coverage and excludes only exact immutable migrations from duplication', () => {
  const settings = readFileSync('.sonarcloud.properties', 'utf8').split('\n')
    .filter(line => line.trim() && !line.startsWith('#'));
  assert.equal(settings.length, 11);
  assert.deepEqual(settings.slice(0,10), [
    'sonar.scanner.autoconfig.enabled=false',
    'sonar.sources=.',
    'sonar.tests=Backend/src/test,.github/scripts,infrastructure/phase07/isolated',
    'sonar.test.inclusions=Backend/src/test/**,.github/scripts/*.test.mjs,infrastructure/phase07/isolated/test_*.py,infrastructure/phase07/isolated/check_memory_budget.py,infrastructure/phase07/isolated/coverage.py',
    'sonar.java.binaries=Backend/target/classes',
    'sonar.java.test.binaries=Backend/target/test-classes',
    'sonar.junit.reportPaths=Backend/target/surefire-reports',
    'sonar.coverage.jacoco.xmlReportPaths=Backend/target/site/jacoco/jacoco.xml',
    'sonar.javascript.lcov.reportPaths=Backend/target/site/node/lcov.info',
    'sonar.coverageReportPaths=Backend/target/site/python/coverage.xml',
  ]);
  assert.ok(settings[10].startsWith('sonar.cpd.exclusions='));
  const paths = settings[10].slice('sonar.cpd.exclusions='.length).split(',');
  const expected = [
    'Backend/src/main/resources/db/migration/billing/V1__create_billing_schema.sql',
    'Backend/src/main/resources/db/migration/billing/V4__commit_expired_order_cancellation_outcomes.sql',
    'Backend/src/main/resources/db/migration/billing/V6__cast_order_read_results_to_text.sql',
    'Backend/src/main/resources/db/migration/billing/V7__fix_create_order_feature_snapshot_coalesce.sql',
    'Backend/src/main/resources/db/migration/platform/V1__create_platform_schema.sql',
    'Backend/src/main/resources/db/migration/platform/V2__authentication_foundation.sql',
    'Backend/src/main/resources/db/migration/platform/V3__mfa_and_account_protection.sql',
    'Backend/src/main/resources/db/migration/platform/V4__mfa_lock_and_webauthn_options.sql',
    'Backend/src/main/resources/db/migration/platform/V5__authorization_step_up_approval_audit.sql',
    'Backend/src/main/resources/db/migration/platform/V6__authorization_audit_correlation.sql',
    'Backend/src/main/resources/db/migration/platform/V7__expire_dual_approval_on_consumption.sql',
    'Backend/src/main/resources/db/migration/platform/V8__platform_authorization_and_role_assignment.sql',
    'Backend/src/main/resources/db/migration/platform/V9__bind_authorization_operations_and_retire_obsolete_functions.sql',
    'Backend/src/main/resources/db/migration/platform/V10__platform_admin_authenticator_trust.sql',
    'Backend/src/main/resources/db/migration/platform/V11__customer_registration_lifecycle_and_company_foundation.sql',
    'Backend/src/main/resources/db/migration/platform/V12__require_verification_delivery_for_customer_registration.sql',
    'Backend/src/main/resources/db/migration/platform/V14__product_catalog_and_versioned_plans.sql',
    'Backend/src/main/resources/db/migration/platform/V15__membership_lifecycle_and_invitations.sql',
    'Backend/src/main/resources/db/migration/platform/V17__secure_stage06_mutations.sql',
    'Backend/src/main/resources/db/migration/platform/V18__harden_stage06_support_authorization.sql',
    'Backend/src/main/resources/db/migration/platform/V20__platform_administrator_bootstrap_enrollment_sessions_policy.sql',
    'Backend/src/main/resources/db/migration/platform/V22__bind_platform_admin_login_credentials.sql',
    'Backend/src/main/resources/db/migration/platform/V23__registration_policy_independent_dual_approval.sql',
    'Backend/src/main/resources/db/migration/platform/V24__harden_policy_approval_and_bootstrap.sql',
    'Backend/src/main/resources/db/migration/platform/V25__administrator_cryptographic_ceremonies.sql',
    'Backend/src/main/resources/db/migration/platform/V26__administrator_session_timestamp_consistency.sql',
    'Backend/src/main/resources/db/migration/platform/V28__persist_verified_administrator_registration_evidence.sql',
    'Backend/src/main/resources/db/migration/billing/V10__qualify_payment_attempt_number.sql',
    'Backend/src/main/resources/db/migration/billing/V11__bind_payment_event_receipts_to_attempts.sql',
    'Backend/src/main/resources/db/migration/billing/V12__materialize_payment_event_claim_candidates.sql',
    'Backend/src/main/resources/db/migration/billing/V13__payhere_sandbox_checkout_and_notifications.sql',
    'Backend/src/main/resources/db/migration/billing/V14__payhere_retrieval_and_reconciliation.sql',
    'Backend/src/main/resources/db/migration/billing/V15__revalidate_payhere_discovery_clock_and_leases.sql',
    'Backend/src/main/resources/db/migration/billing/V16__subscriptions_periods_and_provisioning_contract.sql',
    'Backend/src/main/resources/db/migration/billing/V17__durable_verified_payment_eligibility.sql',
    'Backend/src/main/resources/db/migration/billing/V20__billing_administration_and_refunds.sql',
    'Backend/src/main/resources/db/migration/billing/V21__administration_audit_and_refund_conflict_checks.sql',
    'Backend/src/main/resources/db/migration/platform/V29__billing_order_authorization_and_audit.sql',
    'Backend/src/main/resources/db/migration/billing/V2__billing_orders_and_idempotency.sql',
    'Backend/src/main/resources/db/migration/platform/V30__allow_entitlement_independent_billing_sessions.sql',
    'Backend/src/main/resources/db/migration/platform/V32__align_mfa_token_membership_status.sql',
    'Backend/src/main/resources/db/migration/platform/V33__billing_simulator_audit_actions.sql',
    'Backend/src/main/resources/db/migration/platform/V34__authoritative_subscription_access.sql',
    'Backend/src/main/resources/db/migration/platform/V37__billing_administration_audit.sql',
    'Backend/src/main/resources/db/migration/billing/V3__billing_order_idempotency_reservation.sql',
    'Backend/src/main/resources/db/migration/billing/V8__simulated_payment_attempts_and_event_inbox.sql',
    'Backend/src/main/resources/db/migration/billing/V9__fix_payment_event_claim_ordering.sql',
    'Backend/src/main/resources/db/migration/billing/V26__billing_readiness_evidence_and_activation_fence.sql',
    'Backend/src/main/resources/db/migration/billing/V27__billing_readiness_generation_fence.sql',
    'Backend/src/main/resources/db/migration/billing/V28__billing_readiness_failure_fence.sql',
    'Backend/src/main/resources/db/migration/billing/V29__billing_readiness_profile_alias_correction.sql',
    'Backend/src/main/resources/db/migration/billing/V30__billing_readiness_row_alias_correction.sql',
    'Backend/src/main/resources/db/migration/billing/V31__billing_readiness_claim_and_lock_fence.sql',
    'Backend/src/main/resources/db/migration/billing/V32__billing_review_period_readiness_selection.sql',
    'Backend/src/main/resources/db/migration/billing/V33__atomic_tenant_activation.sql',
    'Backend/src/main/resources/db/migration/billing/V34__attested_worker_backend_identity.sql',
    'Backend/src/main/resources/db/migration/billing/V35__bind_activation_evidence_to_execution_uuid.sql',
    'Backend/src/main/resources/db/migration/platform/V39__credential_nonce_and_tenant_connection_admission.sql',
    'Backend/src/main/resources/db/migration/platform/V40__tenant_registry_and_initialization_contracts.sql',
    'Backend/src/main/resources/db/migration/platform/V41__durable_provisioning_and_activation_metadata.sql',
    'Backend/src/main/resources/db/migration/platform/V42__tenant_transaction_authority_and_routes.sql',
    'Backend/src/main/resources/db/migration/platform/V43__current_tenant_context_and_renewal_locks.sql',
    'Backend/src/main/resources/db/migration/platform/V44__tenant_assurance_commit_fence.sql',
    'Backend/src/main/resources/db/migration/platform/V48__bounded_tenant_generation_capacity.sql',
    'infrastructure/postgres/tenant_provisioning_capabilities.sql',
    'infrastructure/postgres/tenant_provisioning_recovery_capabilities.sql',
    'infrastructure/postgres/tenant_provisioning_inspection_capabilities.sql',
    'infrastructure/postgres/tenant_provisioning_execution_capabilities.sql',
  ];
  assert.equal(paths.length, 68);
  assert.deepEqual(paths, expected);
  assert.equal(new Set(paths).size, paths.length);
  const pinnedHistoricalCapabilities = [
    'infrastructure/postgres/tenant_provisioning_capabilities.sql',
    'infrastructure/postgres/tenant_provisioning_recovery_capabilities.sql',
    'infrastructure/postgres/tenant_provisioning_inspection_capabilities.sql',
    'infrastructure/postgres/tenant_provisioning_execution_capabilities.sql',
  ];
  assert.ok(paths.every(path => pinnedHistoricalCapabilities.includes(path) || /^Backend\/src\/main\/resources\/db\/migration\/(platform|billing)\/V[1-9][0-9]*__[^/]+\.sql$/.test(path)));
  assert.ok(paths.every(path => !/[?*]/.test(path)));
});

test('Gitleaks exceptions contain only the 35 exact owner-approved fingerprints', () => {
  const expected = [
    'f8732921a9b1127064990557c2eb407c9efbc901:docs/security/phase04-authentication-foundation.md:generic-api-key:107',
    'f8732921a9b1127064990557c2eb407c9efbc901:docs/security/security-acceptance-criteria.md:generic-api-key:191',
    'c37dab57a60697d5a2c32065200481cbafec813e:docs/security/phase04-authentication-foundation.md:generic-api-key:107',
    'c37dab57a60697d5a2c32065200481cbafec813e:docs/security/security-acceptance-criteria.md:generic-api-key:191',
    '4a105e1c2b69891c677efc6d4a5bf4774eae8f47:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereMerchantHttpFixture.java:generic-api-key:15',
    '4a32e66ddd0b4e1c4daa0d2a81018c94dfdad769:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereHostedPaymentProviderTest.java:generic-api-key:14',
    '4a32e66ddd0b4e1c4daa0d2a81018c94dfdad769:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:1016',
    'e5aff2ba725a95b0e8585b4901101c53ae290805:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereChecksumTest.java:generic-api-key:12',
    'e5aff2ba725a95b0e8585b4901101c53ae290805:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereConfigurationTest.java:generic-api-key:19',
    '101995415d0dae2816a4b55e952c73322276622b:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:425',
    '101995415d0dae2816a4b55e952c73322276622b:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:439',
    '101995415d0dae2816a4b55e952c73322276622b:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:566',
    '101995415d0dae2816a4b55e952c73322276622b:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:594',
    '364bc2ed4a7d1b1e37b48d489633aba5bee707ea:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:554',
    '364bc2ed4a7d1b1e37b48d489633aba5bee707ea:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:581',
    'cd9074fe736b8a040d459016280f649e17215e47:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:356',
    'cd9074fe736b8a040d459016280f649e17215e47:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:370',
    'cd9074fe736b8a040d459016280f649e17215e47:docs/security/phase04-authentication-foundation.md:generic-api-key:107',
    'cd9074fe736b8a040d459016280f649e17215e47:docs/security/security-acceptance-criteria.md:generic-api-key:191',
    '75db25b82becb30aadd66c4bcf20da543d054fd2:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:339',
    '75db25b82becb30aadd66c4bcf20da543d054fd2:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:353',
    'f75520af7b62698e13c0e16ac2ec58b34530372f:docs/security/phase04-authentication-foundation.md:generic-api-key:107',
    'f75520af7b62698e13c0e16ac2ec58b34530372f:docs/security/security-acceptance-criteria.md:generic-api-key:191',
    'a75ff1907dccc0142c2c50378d434e360aba7c2e:docs/security/phase04-authentication-foundation.md:generic-api-key:107',
    'a75ff1907dccc0142c2c50378d434e360aba7c2e:docs/security/security-acceptance-criteria.md:generic-api-key:191',
    '414ec640936e187b62f94078392911fb755500ce:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereChecksumTest.java:generic-api-key:12',
    '414ec640936e187b62f94078392911fb755500ce:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereConfigurationTest.java:generic-api-key:19',
    '414ec640936e187b62f94078392911fb755500ce:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereHostedPaymentProviderTest.java:generic-api-key:14',
    '414ec640936e187b62f94078392911fb755500ce:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereMerchantHttpFixture.java:generic-api-key:15',
    '414ec640936e187b62f94078392911fb755500ce:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:454',
    '414ec640936e187b62f94078392911fb755500ce:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:468',
    '414ec640936e187b62f94078392911fb755500ce:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:595',
    '414ec640936e187b62f94078392911fb755500ce:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:623',
    '414ec640936e187b62f94078392911fb755500ce:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:1571',
    '1fe42764d9a21ba2f3ceecaf348c8045466f1b6c:.github/scripts/tenant-provisioning.test.mjs:generic-api-key:171',
  ];
  const actual = readFileSync('.gitleaksignore', 'utf8').trim().split('\n');
  assert.deepEqual(actual, expected);
  assert.equal(actual.length, 35);
  assert.equal(new Set(actual).size, 35);
  assert.ok(actual.every(value => /^[a-f0-9]{40}:[A-Za-z0-9_./-]+:generic-api-key:[0-9]+$/.test(value)));
});

before(() => {
  const probe = join(root, 'ArchiveAnchorProbe.java');
  writeFileSync(probe, String.raw`
import java.nio.file.*;
import java.util.*;
class ArchiveAnchorProbe {
  static class TrackedDirectory implements SecureDirectoryStream<Path> {
    TrackedDirectory child;
    Throwable openFailure, closeFailure;
    boolean closed;
    int closes;
    static void fail(Throwable failure) throws java.io.IOException {
      if (failure instanceof java.io.IOException io) throw io;
      if (failure instanceof RuntimeException runtime) throw runtime;
      if (failure instanceof Error error) throw error;
    }
    public SecureDirectoryStream<Path> newDirectoryStream(Path path, LinkOption... options) throws java.io.IOException {
      if (closed || !Arrays.equals(options, new LinkOption[]{LinkOption.NOFOLLOW_LINKS})) throw new AssertionError("Unanchored or following open");
      fail(openFailure);
      if (child == null) throw new AssertionError("Unexpected child open");
      return child;
    }
    public void close() throws java.io.IOException {
      if (closed) return;
      closed = true; closes++;
      fail(closeFailure);
    }
    public Iterator<Path> iterator() { throw new UnsupportedOperationException(); }
    public java.nio.channels.SeekableByteChannel newByteChannel(Path path, Set<? extends OpenOption> options, java.nio.file.attribute.FileAttribute<?>... attrs) { throw new UnsupportedOperationException(); }
    public void deleteFile(Path path) { throw new UnsupportedOperationException(); }
    public void deleteDirectory(Path path) { throw new UnsupportedOperationException(); }
    public void move(Path path, SecureDirectoryStream<Path> target, Path destination) { throw new UnsupportedOperationException(); }
    public <V extends java.nio.file.attribute.FileAttributeView> V getFileAttributeView(Class<V> type) { throw new UnsupportedOperationException(); }
    public <V extends java.nio.file.attribute.FileAttributeView> V getFileAttributeView(Path path, Class<V> type, LinkOption... options) { throw new UnsupportedOperationException(); }
  }
  static void resourceLifecycle(String mode) throws Exception {
    if (mode.equals("resource-normal")) {
      var root = new TrackedDirectory(); var middle = new TrackedDirectory(); var leaf = new TrackedDirectory();
      root.child = middle; middle.child = leaf;
      try (var result = PrepareBootScan.walkSecureDirectory(root, Path.of("first/second"))) {
        if (result != leaf || !root.closed || !middle.closed || leaf.closed) throw new AssertionError("Wrong ownership at return");
      }
      if (root.closes != 1 || middle.closes != 1 || leaf.closes != 1) throw new AssertionError("Normal close lifecycle");
      var only = new TrackedDirectory();
      try (var result = PrepareBootScan.walkSecureDirectory(only, Path.of("/"))) {
        if (result != only || only.closed) throw new AssertionError("Root handle ownership");
      }
      if (!only.closed) throw new AssertionError("Root handle not closed by caller");
      return;
    }
    for (Throwable failure : new Throwable[]{new java.io.IOException("deliberate"), new IllegalStateException("deliberate"), new AssertionError("deliberate")}) {
      var root = new TrackedDirectory(); var middle = new TrackedDirectory(); var leaf = new TrackedDirectory();
      root.child = middle; middle.child = leaf;
      boolean closeFailure = mode.equals("resource-close-failure");
      var cleanupFailure = new java.io.IOException("deliberate cleanup failure");
      if (closeFailure) { middle.closeFailure = failure; leaf.closeFailure = cleanupFailure; }
      else middle.openFailure = failure;
      try (var unexpected = PrepareBootScan.walkSecureDirectory(root, Path.of("first/second"))) {
        throw new AssertionError("Expected lifecycle failure");
      } catch (Throwable actual) {
        if (actual != failure) throw new AssertionError("Primary exception replaced", actual);
        if (closeFailure && (actual.getSuppressed().length != 1 || actual.getSuppressed()[0] != cleanupFailure)) throw new AssertionError("Cleanup exception not suppressed");
      }
      if (!root.closed || !middle.closed || closeFailure != leaf.closed) throw new AssertionError("Exceptional close lifecycle");
      if (root.closes != 1 || middle.closes != 1 || leaf.closes != (closeFailure ? 1 : 0)) throw new AssertionError("Wrong resource ownership");
    }
  }
  public static void main(String[] args) throws Exception {
    if (args[0].startsWith("resource-")) { resourceLifecycle(args[0]); return; }
    if (args[0].equals("grammar")) {
      String old="[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)+";
      var random=new Random(14);
      for(int n=0;n<10000;n++) {
        var value=new StringBuilder();
        for(int i=random.nextInt(50);i>0;i--)value.append("Aa19_$.!-".charAt(random.nextInt(9)));
        if(PrepareBootScan.validStartClass(value.toString())!=value.toString().matches(old))throw new AssertionError("Class grammar mismatch");
      }
      if(!PrepareBootScan.validStartClass("a.".repeat(12000)+"A"))throw new AssertionError("Long class rejected");
      return;
    }
    if (args[0].equals("unsupported")) {
      var uri=java.net.URI.create("jar:"+Path.of(args[1]).resolve("probe.zip").toUri());
      try(var filesystem=FileSystems.newFileSystem(uri,Map.of("create","true"))) {
        try(var unexpected=PrepareBootScan.secureDirectory(filesystem.getPath("/"))) {throw new AssertionError("Unsupported filesystem accepted");}
        catch(java.io.IOException expected){}
      }
      return;
    }
    Path base=Path.of(args[1]),lib=base.resolve("lib"),outside=base.resolve("outside"),moved=base.resolve("moved");
    Files.createDirectory(lib);Files.createDirectory(outside);
    try(var handle=PrepareBootScan.secureDirectory(lib)) {
      Files.move(lib,moved);Files.createSymbolicLink(lib,outside);
      try(var channel=handle.newByteChannel(Path.of("created.jar"),Set.of(StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS))) {
        channel.write(java.nio.ByteBuffer.wrap(new byte[]{1}));
      }
      if(Files.exists(outside.resolve("created.jar"))||!Files.exists(moved.resolve("created.jar")))throw new AssertionError("Directory substitution redirected output");
      Files.createSymbolicLink(moved.resolve("link.jar"),outside.resolve("escaped.jar"));
      try(var unexpected=handle.newByteChannel(Path.of("link.jar"),Set.of(StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS))) {
        throw new AssertionError("Existing symlink accepted");
      }catch(java.io.IOException expected){}
    }
    try(var unexpected=PrepareBootScan.secureDirectory(lib)){throw new AssertionError("Symlink directory followed");}
    catch(java.io.IOException expected){}
    if(Files.exists(outside.resolve("escaped.jar")))throw new AssertionError("Outside write");
  }
}`);
  const compiled = spawnSync(testJavac, ['-cp', classes, '-d', classes, probe], { encoding: 'utf8' });
  assert.equal(compiled.status, 0, compiled.stderr);
});

test('Start-Class validator preserves grammar without recursive matching', () => {
  const result = spawnSync(testJava, ['-Xss1m', '-cp', classes, 'ArchiveAnchorProbe', 'grammar'], { encoding: 'utf8' });
  assert.equal(result.status, 0, result.stderr);
});

test('anchored file creation resists directory substitution and symlink leaves', () => {
  const directory = mkdtempSync(join(root, 'anchor-probe-'));
  const result = spawnSync(testJava, ['-cp', classes, 'ArchiveAnchorProbe', 'anchor', directory], { encoding: 'utf8' });
  assert.equal(result.status, 0, result.stderr);
});


test('archive creation fails closed without secure directory operations', () => {
  const directory = mkdtempSync(join(root, 'unsupported-fs-'));
  const result = spawnSync(testJava, ['-cp', classes, 'ArchiveAnchorProbe', 'unsupported', directory], { encoding: 'utf8' });
  assert.equal(result.status, 0, result.stderr);
});

for (const [mode, description] of [
  ['resource-normal', 'secure directory handles transfer ownership and close on normal completion'],
  ['resource-open-failure', 'secure directory handles close on checked and unchecked opening failures'],
  ['resource-close-failure', 'parent close failures close adopted children and preserve suppressed failures'],
]) {
  test(description, () => {
    const result = spawnSync(testJava, ['-cp', classes, 'ArchiveAnchorProbe', mode], { encoding: 'utf8' });
    assert.equal(result.status, 0, result.stderr);
  });
}
