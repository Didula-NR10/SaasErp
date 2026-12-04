import test from 'node:test';
import assert from 'node:assert/strict';
import { readRoleDefinitions, saveRoleDefinitions } from '../../Frontend/src/roleStorage.js';
import { readHrData, saveEmployee, saveCommissionRates } from '../../Frontend/src/hrStorage.js';
let values = new Map();
globalThis.localStorage = { getItem: key => values.get(key) ?? null, setItem: (key, value) => values.set(key, value) };
const permissions = () => ({ groups: [], items: [], home: true, reports: false });
test('reserved role names reject on read and write without prototype mutation', () => {
  for (const name of ['__proto__','constructor','prototype',' __proto__ ']) {
    values.clear();
    values.set('saas2-role-definitions', JSON.stringify(Object.fromEntries([[name, permissions()]])));
    assert.throws(readRoleDefinitions);
    assert.throws(() => saveRoleDefinitions(Object.fromEntries([[name, permissions()]])));
    assert.equal(Object.prototype.home, undefined);
  }
});
test('roles round-trip canonical permissions and protect Owner', () => {
  values.clear();
  const p = { ...permissions(), unknown: 'discard' };
  const result = saveRoleDefinitions({ Custom: p, Owner: permissions() });
  p.groups.push('bad');
  assert.equal(Object.getPrototypeOf(result), null);
  assert.deepEqual(readRoleDefinitions().Custom, permissions());
  assert.equal(Object.hasOwn(result.Custom, 'unknown'), false);
  assert.equal(result.Owner.reports, true);
  assert.throws(() => saveRoleDefinitions({ Bad: Object.create(permissions()) }));
});
test('HR projects own fields and preserves valid records and amount semantics', () => {
  values.clear();
  values.set('saas2-hr-data', JSON.stringify({ employees:[{id:'1',name:'<b>Éva</b>',employeeCode:'E',unknown:true}], commissionRates:{Phones:1e20,Laptops:0,Accessories:1.5},unknown:true }));
  assert.deepEqual(Object.keys(readHrData()), ['employees','commissionRates']);
  assert.deepEqual(Object.keys(readHrData().employees[0]), ['id','name','employeeCode']);
  assert.equal(readHrData().commissionRates.Phones, 1e20);
  saveEmployee(' Alice ', ' A ');
  assert.equal(readHrData().employees[1].name, 'Alice');
  assert.throws(() => saveEmployee('alice', 'different'));
  assert.throws(() => saveCommissionRates({Phones:-1,Laptops:0,Accessories:0}));
  assert.throws(() => saveCommissionRates({Phones:Infinity,Laptops:0,Accessories:0}));
  assert.throws(() => saveCommissionRates({Phones:NaN,Laptops:0,Accessories:0}));
});
test('malformed or incomplete stored HR data fails closed', () => {
  for (const raw of ['{', 'null', '{}', '{"employees":[],"commissionRates":{}}', '{"employees":[{"id":1}],"commissionRates":{}}']) {
    values.set('saas2-hr-data', raw);assert.throws(readHrData);
  }
});

test('HR persists Unicode and markup-shaped names only as JSON data', () => {
  values.clear();
  const name = 'සිංහල தமிழ் Éva 👩🏽‍💻 <img src=x onerror=alert(1)> "}],"commissionRates":{"Phones":999}';
  const code = '<svg onload=alert(1)> & E\u2028ID';
  saveEmployee(`  ${name}  `, `  ${code}  `);
  saveCommissionRates({ Phones: '1.5', Laptops: 0, Accessories: 1e20 });
  assert.deepEqual([...values.keys()], ['saas2-hr-data']);
  const serialized = JSON.parse(values.get('saas2-hr-data'));
  assert.equal(serialized.employees[0].name, name);
  assert.equal(serialized.employees[0].employeeCode, code);
  assert.deepEqual(Object.keys(serialized.employees[0]), ['id', 'name', 'employeeCode']);
  assert.deepEqual(serialized.commissionRates, { Phones: 1.5, Laptops: 0, Accessories: 1e20 });
  assert.deepEqual(readHrData(), serialized);
});

test('HR revalidates stored text fields before both write paths', () => {
  for (const field of ['id', 'name', 'employeeCode']) {
    values.clear();
    const employee = { id: '1', name: 'Éva', employeeCode: 'E', [field]: { text: '<script>alert(1)</script>' } };
    const raw = JSON.stringify({ employees: [employee], commissionRates: { Phones: 0, Laptops: 0, Accessories: 0 } });
    values.set('saas2-hr-data', raw);
    assert.throws(readHrData);
    assert.throws(() => saveEmployee('Valid new name', 'valid-new-code'));
    assert.throws(() => saveCommissionRates({ Phones: 1, Laptops: 2, Accessories: 3 }));
    assert.equal(values.get('saas2-hr-data'), raw);
  }
});
