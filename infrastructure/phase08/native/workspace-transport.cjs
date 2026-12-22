'use strict';
// Fixed file-based transport. Payloads are UTF-8 stdin data, never shell/program source.
const fs = require('node:fs');
const path = require('node:path');
const {spawnSync} = require('node:child_process');
const ROOT = '/workspace/Backend/target/phase08-native';
const WRITABLE = new Set(['owner-stabilization.log', 'authority-baseline.txt', 'acceptance.json']);
const READABLE = new Set(['run.properties', 'report.json', 'authority-baseline.txt', 'owner-stabilization.log']);
class EvidenceStore {
    constructor(root = ROOT) { this.root = root; }
    directory() {
        fs.mkdirSync(this.root, {recursive: true, mode: 0o700});
        const st = fs.lstatSync(this.root);
        if (!st.isDirectory() || st.isSymbolicLink() || st.uid !== process.getuid() || (st.mode & 0o022)
            || fs.realpathSync(this.root) !== path.resolve(this.root)) throw Error('Private evidence directory rejected');
    }
    check(st) {
        if (!st.isFile() || st.isSymbolicLink() || st.uid !== process.getuid() || (st.mode & 0o777) !== 0o600 || st.nlink !== 1)
            throw Error('Private evidence file rejected');
    }
    read(name) {
        if (!READABLE.has(name)) throw Error('Evidence read name rejected');
        this.directory();
        let fd;
        try {
            fd = fs.openSync(path.join(this.root, name), fs.constants.O_RDONLY | fs.constants.O_NOFOLLOW | fs.constants.O_NONBLOCK);
        } catch (e) {
            if (e.code === 'ENOENT') {
                // A dangling symlink is residue, not an absent journal/baseline.
                try { fs.lstatSync(path.join(this.root, name)); } catch (missing) { if (missing.code === 'ENOENT') return null; throw missing; }
            }
            throw e;
        }
        try { this.check(fs.fstatSync(fd)); return fs.readFileSync(fd, 'utf8'); }
        finally { fs.closeSync(fd); }
    }
    save(name, text, append) {
        if (!WRITABLE.has(name)) throw Error('Evidence write name rejected');
        this.directory();
        const target = path.join(this.root, name);
        let fd;
        try { fd = fs.openSync(target, fs.constants.O_WRONLY | fs.constants.O_CREAT | fs.constants.O_EXCL, 0o600); }
        catch (e) {
            if (e.code !== 'EEXIST') throw e;
            fd = fs.openSync(target, fs.constants.O_WRONLY | fs.constants.O_NOFOLLOW | fs.constants.O_NONBLOCK | (append ? fs.constants.O_APPEND : 0));
        }
        try {
            this.check(fs.fstatSync(fd));
            if (!append) fs.ftruncateSync(fd, 0);
            fs.writeFileSync(fd, text, 'utf8'); fs.fsyncSync(fd);
        } finally { fs.closeSync(fd); }
    }
    journal() {
        const text = this.read('run.properties');
        if (text === null) return {state: 'NONE'};
        const v = {};
        for (const line of text.split(/\r?\n/)) {
            if (line.startsWith('#') || !line.trim()) continue;
            const at = line.indexOf('=');
            if (at > 0) { const key = line.slice(0, at); if (Object.hasOwn(v, key)) throw Error('Duplicate journal key'); v[key] = line.slice(at + 1); }
        }
        if (v.protocol !== 'phase08-native-stabilized-v1' || !['RUNNING', 'RECOVERED', 'COMPLETE'].includes(v.state)
            || !/^[0-9a-f]{64}$/.test(v.bundle || '')) throw Error('Unknown journal protocol/state');
        return {state: v.state, bundle: v.bundle, completed: (v.completed || '').split(',').filter(Boolean)};
    }
    report() {
        const text = this.read('report.json');
        if (text === null) return null;
        try { return JSON.parse(text); } catch (e) { if (e instanceof SyntaxError) return null; throw e; }
    }
    baseline() {
        const value = this.read('authority-baseline.txt');
        if (value === null) return {exists: false};
        if (!/^[0-9a-f]{64}\n?$/.test(value)) throw Error('Authority baseline format rejected');
        return {exists: true, value: value.trim()};
    }
}
function main(args) {
    const [action, name, mode, ...extra] = args;
    const store = new EvidenceStore();
    switch (action) {
        case 'save':
            if (extra.length || !['write', 'append'].includes(mode)) throw Error('Evidence write arguments rejected');
            store.save(name, fs.readFileSync(0, 'utf8'), mode === 'append'); break;
        case 'journal': case 'report': case 'baseline':
            if (args.length !== 1) throw Error('Evidence read arguments rejected');
            process.stdout.write(JSON.stringify(store[action]()) + '\n'); break;
        case 'bundle': {
            if (args.length !== 1) throw Error('Bundle arguments rejected');
            const result = spawnSync('sha256sum', ['--strict', '--quiet', '-c', 'docs/erp/evidence/phase08-stage02/stabilization-files.sha256'], {cwd: '/workspace', stdio: 'inherit', shell: false});
            process.exitCode = result.status === null ? 1 : result.status; break;
        }
        case 'check-probe': {
            if (args.length !== 1) throw Error('Probe arguments rejected');
            const expected = 'PASS transport evidence: "quotes", $(literal), (parenthesis), C:\\path with space\\, λ\nsecond line\n';
            if (!(store.read('owner-stabilization.log') || '').endsWith(expected)) throw Error('UTF-8 evidence roundtrip failed');
            process.stdout.write('PASS private UTF-8 stdin evidence roundtrip\n'); break;
        }
        case 'check-failure-probe':
            if (args.length !== 1) throw Error('Probe arguments rejected');
            if (!(store.read('owner-stabilization.log') || '').trimEnd().split('\n').pop().startsWith('FAIL checkpoint=transport-expected-exit-probe; exit=73; docker '))
                throw Error('Expected Docker failure was not recorded');
            process.stdout.write('PASS expected exit73 failure recorded privately\n'); break;
        case 'argv': process.stdout.write(JSON.stringify(args.slice(1)) + '\n'); break;
        case 'exit-probe':
            if (args.length !== 1) throw Error('Probe arguments rejected');
            process.stderr.write('Expected transport exit probe\n'); process.exitCode = 73; break;
        default: throw Error('Transport operation rejected');
    }
}
module.exports = {EvidenceStore, main};
if (require.main === module) {
    try { main(process.argv.slice(2)); }
    catch (error) { process.stderr.write('Workspace transport failed: ' + error.message + '\n'); process.exitCode = 1; }
}
