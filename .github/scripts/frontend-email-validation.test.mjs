import test from 'node:test';
import assert from 'node:assert/strict';
import { isOptionalEmail } from '../../Frontend/src/emailValidation.js';
const old = value => !value.trim() || /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value.trim());
test('email grammar is unchanged across exhaustive short inputs and edge cases', () => {
  const alphabet = ['a', '.', '@', ' ', '\n', 'é'];
  let values = [''];
  for (let length = 0; length < 6; length++) {
    for (const value of values) assert.equal(isOptionalEmail(value), old(value), JSON.stringify(value));
    values = values.flatMap(value => alphabet.map(char => value + char));
  }
  for (const value of ['a@b..', 'a@.b.c', ' a+b@c.d ', 'a@b.c\n', 'a@b.c@d', 'a'.repeat(10000)+'@b.c'])
    assert.equal(isOptionalEmail(value), old(value));
});
test('adversarial input has bounded linear processing', () => {
  assert.equal(isOptionalEmail('a@'+'a.'.repeat(250000)+'a@'), false);
  assert.equal(isOptionalEmail('a@'+'a.'.repeat(250000)+'a'), true);
});
