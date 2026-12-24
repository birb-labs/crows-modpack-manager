import { describe, expect, it } from 'vitest';
import { hashPassword, verifyPassword, verifyTotp } from '../src/crypto';

describe('password hash', () => {
  it('verifies only with the same password and pepper', async () => {
    const stored = await hashPassword('pepper', 'correct horse');
    expect(stored).toMatch(/^pbkdf2-p\$100000\$[\w-]+\$[\w-]+$/);
    expect(await verifyPassword('pepper', 'correct horse', stored)).toBe(true);
    expect(await verifyPassword('pepper', 'wrong horse', stored)).toBe(false);
    expect(await verifyPassword('other', 'correct horse', stored)).toBe(false);
    expect(await verifyPassword('pepper', 'correct horse', stored.replace('pbkdf2-p', 'md5'))).toBe(false);
  });
});

describe('TOTP', () => {
  const secret = 'GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ';

  it('accepts the RFC 6238 vector only near its time', async () => {
    expect(await verifyTotp(secret, '287082', 59_000)).toBe(true);
    expect(await verifyTotp(secret, '287082', 149_000)).toBe(false);
  });
});
