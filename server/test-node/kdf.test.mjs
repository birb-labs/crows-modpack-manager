import assert from 'node:assert/strict';
import { test } from 'node:test';
import { deriveKey, newSalt } from '../public/kdf.js';

const SALT = 'AAECAwQFBgcICQoLDA0ODw';
const KEY = 'xIO5p8fYuayMzp2F-BWLYQCDWfp0QbSiaVKJ3S3wgN4';

test('matches the shared vector, whatever the unicode form', async () => {
  const password = 's\u00e9nha \u00e7orreta';
  assert.equal(await deriveKey(password, SALT, 600_000), KEY);
  assert.equal(await deriveKey(password.normalize('NFD'), SALT, 600_000), KEY);
});

test('refuses a weak or absurd iteration count', async () => {
  for (const iterations of [1, 599_999, 2_000_001, NaN]) {
    await assert.rejects(deriveKey('12345678', SALT, iterations), /invalid_iterations/);
  }
});

test('creates a fresh 16 byte salt', () => {
  assert.match(newSalt(), /^[\w-]{22}$/);
  assert.notEqual(newSalt(), newSalt());
});
