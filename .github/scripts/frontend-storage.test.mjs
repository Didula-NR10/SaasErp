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
