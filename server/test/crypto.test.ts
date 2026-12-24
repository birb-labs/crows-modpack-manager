import { describe, expect, it } from 'vitest';
import { fakeSalt, kdfOf, storeKey, verifyKey, verifyTotp } from '../src/crypto';

describe('stored password', () => {
  const key = 'k'.repeat(43);
  const salt = 'AAECAwQFBgcICQoLDA0ODw';

  it('verifies only with the same key and pepper', async () => {
    const stored = await storeKey('pepper', salt, key);
    expect(stored).toMatch(/^client\$600000\$AAECAwQFBgcICQoLDA0ODw\$[\w-]{43}$/);
    expect(stored).not.toContain(key);
    expect(await verifyKey('pepper', key, stored)).toBe(true);
    expect(await verifyKey('pepper', 'x'.repeat(43), stored)).toBe(false);
    expect(await verifyKey('other', key, stored)).toBe(false);
    expect(await verifyKey('pepper', key, stored.replace('client', 'md5'))).toBe(false);
    expect(kdfOf(stored)).toEqual({ salt, iterations: 600_000 });
  });

  it('invents a stable salt for unknown accounts', async () => {
    const first = await fakeSalt('pepper', 'Ghost');
    expect(first).toMatch(/^[\w-]{22}$/);
    expect(await fakeSalt('pepper', 'ghost')).toBe(first);
    expect(await fakeSalt('pepper', 'other')).not.toBe(first);
    expect(await fakeSalt('other', 'ghost')).not.toBe(first);
  });
});

describe('TOTP', () => {
  const secret = 'GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ';

  it('accepts the RFC 6238 vector only near its time', async () => {
    expect(await verifyTotp(secret, '287082', 59_000)).toBe(true);
    expect(await verifyTotp(secret, '287082', 149_000)).toBe(false);
  });
});
