import test from 'node:test';
import assert from 'node:assert/strict';
import * as fs from 'node:fs';
import {tmpdir} from 'node:os';
import {join, resolve} from 'node:path';
import {createHash} from 'node:crypto';
import {createRequire} from 'node:module';
import {spawnSync} from 'node:child_process';
const require = createRequire(import.meta.url);
const helper = resolve('infrastructure/phase08/native/workspace-transport.cjs');
const {EvidenceStore} = require(helper);
const coordinator = fs.readFileSync('infrastructure/phase08/native/accept-stabilized.ps1', 'utf8');
function fixture(run) {
    const root = fs.mkdtempSync(join(tmpdir(), 'phase08 transport space-'));
    try { run(new EvidenceStore(root), root); }
    finally { fs.rmSync(root, {recursive: true, force: true}); }
}
test('real evidence files preserve quotes, command-like text, Unicode, CRLF and append boundaries', () => fixture((store, root) => {
    const first = 'before "quoted" $(touch SHOULD_NOT_EXIST); (x) \\ C:\\space path\\ λ\r\nnext\n';
    store.save('owner-stabilization.log', first, false);
    store.save('owner-stabilization.log', 'FAIL expected injected exit=73\n', true);
    assert.equal(fs.readFileSync(join(root, 'owner-stabilization.log'), 'utf8'), first + 'FAIL expected injected exit=73\n');
    assert.equal(fs.statSync(join(root, 'owner-stabilization.log')).mode & 0o777, 0o600);
    assert.equal(fs.existsSync(join(root, 'SHOULD_NOT_EXIST')), false);
    store.save('acceptance.json', '{"status":"PENDING_HOST_CLEANUP"}\n', false);
    store.save('acceptance.json', '{"status":"PASS"}\n', false);
    assert.equal(fs.readFileSync(join(root, 'acceptance.json'), 'utf8'), '{"status":"PASS"}\n');
}));
test('unsafe modes, nonfiles, hardlinks and symlinks cannot overwrite private evidence', () => fixture((store, root) => {
    const target = join(root, 'owner-stabilization.log');
    store.save('owner-stabilization.log', 'prior private failure', false);
    fs.chmodSync(target, 0o644);
    assert.throws(() => store.save('owner-stabilization.log', 'bad', false), /Private evidence file/);
    assert.equal(fs.readFileSync(target, 'utf8'), 'prior private failure');
    fs.chmodSync(target, 0o600);
    fs.linkSync(target, join(root, 'link'));
    assert.throws(() => store.save('owner-stabilization.log', 'bad', true), /Private evidence file/);
    fs.unlinkSync(join(root, 'link'));
    fs.renameSync(target, join(root, 'original'));
    fs.symlinkSync(join(root, 'original'), target);
    assert.throws(() => store.save('owner-stabilization.log', 'bad', false));
    assert.equal(fs.readFileSync(join(root, 'original'), 'utf8'), 'prior private failure');
    fs.unlinkSync(target); fs.mkdirSync(target);
    assert.throws(() => store.save('owner-stabilization.log', 'bad', false));
}));
test('private readers deny unsafe modes and dangling symlinks rather than claiming missing receipts', () => fixture((store, root) => {
    assert.deepEqual(store.journal(), {state: 'NONE'});
    assert.deepEqual(store.baseline(), {exists: false});
    assert.equal(store.report(), null);
    fs.symlinkSync(join(root, 'missing'), join(root, 'run.properties'));
    assert.throws(() => store.journal());
    fs.unlinkSync(join(root, 'run.properties'));
    fs.writeFileSync(join(root, 'report.json'), '{"status":"PASS"}', {mode: 0o644});
    assert.throws(() => store.report(), /Private evidence file/);
}));
test('directory ownership boundary, exact file names and traversal deny before writes', () => fixture((store, root) => {
    for (const name of ['../outside', 'native.log', 'report.json', 'run.properties', '/tmp/other'])
        assert.throws(() => store.save(name, 'bad', false), /write name/);
    fs.chmodSync(root, 0o777);
    assert.throws(() => store.save('owner-stabilization.log', 'bad', true), /directory/);
    fs.chmodSync(root, 0o700);
    const link = root + '-link'; fs.symlinkSync(root, link);
    try { assert.throws(() => new EvidenceStore(link).save('owner-stabilization.log', 'bad', true)); }
    finally { fs.unlinkSync(link); }
}));
test('journal/report/baseline readers retain protocol, states and exact digest assertions', () => fixture((store, root) => {
    const journal = join(root, 'run.properties');
    fs.writeFileSync(journal, '# owned metadata\nprotocol=phase08-native-stabilized-v1\nstate=COMPLETE\nbundle=' + 'a'.repeat(64) + '\ncompleted=legacy-upgrade-no-billing-effects,exact-cleanup\n', {mode: 0o600});
    assert.deepEqual(store.journal(), {state:'COMPLETE', bundle:'a'.repeat(64), completed:['legacy-upgrade-no-billing-effects','exact-cleanup']});
    fs.appendFileSync(journal, 'state=RUNNING\n'); assert.throws(() => store.journal(), /Duplicate/);
    fs.writeFileSync(journal, 'protocol=unknown\nstate=COMPLETE\nbundle=' + 'a'.repeat(64));
    assert.throws(() => store.journal(), /protocol/);
    fs.writeFileSync(join(root, 'report.json'), 'partial {', {mode: 0o600}); assert.equal(store.report(), null);
    store.save('authority-baseline.txt', 'a'.repeat(64) + '\n', false);
    assert.deepEqual(store.baseline(), {exists:true, value:'a'.repeat(64)});
    store.save('authority-baseline.txt', 'unknown', false); assert.throws(() => store.baseline(), /format/);
}));
test('file-based native argv and exact nonzero stderr/exit need no Bash quoting', () => {
    const expected = ['', 'two words', '"quoted"', 'C:\\path with space\\', '$(literal); (x)', 'first\nsecond', 'λ'];
    const result = spawnSync(process.execPath, [helper, 'argv', ...expected], {encoding:'utf8'});
    assert.equal(result.status, 0); assert.deepEqual(JSON.parse(result.stdout), expected);
    const failure = spawnSync(process.execPath, [helper, 'exit-probe'], {encoding:'utf8'});
    assert.equal(failure.status, 73); assert.equal(failure.stderr, 'Expected transport exit probe\n');
    const invalid = spawnSync(process.execPath, [helper, 'unknown'], {encoding:'utf8'});
    assert.equal(invalid.status, 1); assert.match(invalid.stderr, /operation rejected/);
});
test('thin host bridge passes only fixed files and argv without program-source marshalling',()=>{
 assert.ok(!coordinator.includes('ProcessStartInfo'));
 assert.ok(!/['"](?:bash|sh|node)['"]\s*,\s*['"]-(?:c|e)['"]/.test(coordinator));
 assert.ok(!coordinator.includes('InputText'));
 assert.ok(coordinator.includes('function Invoke-OwnerDocker([string[]]$A)'));
 assert.ok(coordinator.includes('& docker.exe @A'));
 assert.ok(!/function\s+docker\b/i.test(coordinator), 'host wrapper must not shadow the Docker executable');
 assert.ok(!/Docker @\(/.test(coordinator));
 assert.ok(coordinator.includes("'--scope'"));assert.ok(coordinator.includes("'--repair'"));
 assert.ok(coordinator.includes("'--postflight'"));
});
test('privileged operations use only TEST socket while native verifier stays restricted',()=>{
 const db=fs.readFileSync('infrastructure/phase08/native/postgres-acceptance.sh','utf8');
 const native=fs.readFileSync('infrastructure/phase08/native/finish-native.sh','utf8');
 assert.ok(db.includes('[[ $(id -un) = postgres ]]'));
 for(const part of ['psql -X -w','-h /var/run/postgresql','-U hich_dev','--dbname=hich_erp_test','ON_ERROR_STOP=1'])assert.ok(db.includes(part));
 assert.ok(!native.includes('hich_dev'));assert.ok(!native.includes('--prepare'));
 assert.ok(native.includes('verify-core.sh --verify'));assert.ok(native.includes('verify-core.sh --recover'));
 assert.ok(native.includes('exit "$code"'));
});
test('both host cleanups remain mandatory and cannot turn a failed native run into PASS',()=>{
 const accept=coordinator.lastIndexOf("'--accept'");
 assert.ok(coordinator.indexOf("'rm','-rf','--',$remote")<accept);
 assert.ok(coordinator.indexOf('Remove-Item -LiteralPath $local')<accept);
 assert.ok(coordinator.indexOf('if ($null -ne $failure)')<accept);
 assert.ok(coordinator.indexOf('if ($cleanup.Count -gt 0)')<accept);
 assert.ok(coordinator.includes("$remote = '/tmp/phase08-stabilized.' + [Guid]::NewGuid().ToString('N')"));
});
test('actual file-based CLI carries UTF8 stdin and validates evidence/failure logging in an isolated root', () => fixture((store, root) => {
    const original = fs.readFileSync(helper, 'utf8');
    const anchor = "const ROOT = '/workspace/Backend/target/phase08-native';";
    assert.ok(original.includes(anchor));
    const copied = join(root, 'transport-fixture.cjs');
    fs.writeFileSync(copied, original.replace(anchor, 'const ROOT = ' + JSON.stringify(root) + ';'));
    const run = (args, input='') => spawnSync(process.execPath, [copied, ...args], {input, encoding:'utf8'});
    const probe = 'PASS transport evidence: "quotes", $(literal), (parenthesis), C:\\path with space\\, λ\nsecond line\n';
    assert.equal(run(['save','owner-stabilization.log','write'], 'earlier owner failure\n').status, 0);
    assert.equal(run(['save','owner-stabilization.log','append'], probe).status, 0);
    assert.equal(run(['check-probe']).status, 0);
    assert.equal(fs.readFileSync(join(root, 'owner-stabilization.log'), 'utf8'), 'earlier owner failure\n' + probe);
    assert.equal(run(['save','owner-stabilization.log','append'], 'FAIL checkpoint=transport-expected-exit-probe; exit=73; docker isolated-fixture\n').status, 0);
    assert.equal(run(['check-failure-probe']).status, 0);
    store.save('owner-stabilization.log', 'later unrelated log line\n', true);
    assert.equal(run(['check-failure-probe']).status, 1, 'old matching failure must not attest the current append');
    assert.equal(run(['save','owner-stabilization.log','unknown'], 'bad').status, 1);
    const before = fs.readFileSync(join(root, 'owner-stabilization.log'), 'utf8');
    fs.chmodSync(join(root, 'owner-stabilization.log'), 0o644);
    assert.equal(run(['save','owner-stabilization.log','write'], 'must not overwrite').status, 1);
    assert.equal(fs.readFileSync(join(root, 'owner-stabilization.log'), 'utf8'), before);
}));
