import { describe, expect, it } from 'vitest';
import { env } from 'cloudflare:workers';
import { hotp, newTotpSecret } from '../src/crypto';
import { createLink } from '../src/links';
import { b64url } from '../src/util';
import { api, createUser, exchange, KEY, login, run, SALT } from './helpers';

const NEW_KEY = 'n'.repeat(43);
const redeem = (token: string) => api('/web/link', { body: { token, key: NEW_KEY, salt: SALT } });
const linkStatus = async (token: string, kind: 'reset' | 'passkey') =>
  kind === 'reset' ? (await redeem(token)).status : (await api('/web/passkey/register/options', { body: { token } })).status;
const count = async (table: string, userId: string) =>
  (await env.DB.prepare(`SELECT COUNT(*) AS n FROM ${table} WHERE user_id = ?`).bind(userId).first<{ n: number }>())!.n;

const cbor = (value: unknown): number[] => {
  const head = (major: number, length: number) =>
    length < 24 ? [(major << 5) | length] : length < 256 ? [(major << 5) | 24, length] : [(major << 5) | 25, length >> 8, length & 255];
  if (typeof value === 'number') return value >= 0 ? head(0, value) : head(1, -1 - value);
  if (typeof value === 'string') return [...head(3, value.length), ...new TextEncoder().encode(value)];
  if (value instanceof Uint8Array) return [...head(2, value.length), ...value];
  const entries = [...(value as Map<unknown, unknown>)];
  return [...head(5, entries.length), ...entries.flatMap(([key, item]) => [...cbor(key), ...cbor(item)])];
};

// A "none" attestation is all the server verifies, so a real registration needs no authenticator
const registerPasskey = async (session: string) => {
  const link = (await api('/api/me/passkeys/link', { token: session, body: { key: KEY } })).body.url.split('#')[1];
  const options = (await api('/web/passkey/register/options', { body: { token: link } })).body;
  const pair = (await crypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign'])) as CryptoKeyPair;
  const point = new Uint8Array((await crypto.subtle.exportKey('raw', pair.publicKey)) as ArrayBuffer);
  const id = crypto.getRandomValues(new Uint8Array(16));
  const cose = new Map<number, unknown>([[1, 2], [3, -7], [-1, 1], [-2, point.slice(1, 33)], [-3, point.slice(33)]]);
  const rpIdHash = new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode('crows.birblabs.com')));
  const authData = new Uint8Array([...rpIdHash, 0x45, 0, 0, 0, 0, ...new Uint8Array(16), 0, id.length, ...id, ...cbor(cose)]);
  const attestation = new Uint8Array(cbor(new Map<string, unknown>([['fmt', 'none'], ['attStmt', new Map()], ['authData', authData]])));
  const clientData = new TextEncoder().encode(
    JSON.stringify({ type: 'webauthn.create', challenge: options.challenge, origin: 'https://crows.birblabs.com' }),
  );
  const response = {
    id: b64url(id),
    rawId: b64url(id),
    type: 'public-key',
    clientExtensionResults: {},
    response: { clientDataJSON: b64url(clientData), attestationObject: b64url(attestation) },
  };
  return api('/web/passkey/register/verify', { body: { token: link, name: 'Key', response } });
};

describe('administering oneself', () => {
  it('is refused, so a stolen token cannot replace the password or the second factor', async () => {
    for (const role of ['root', 'admin']) {
      const user = await createUser({ username: `self-${role}`, role });
      for (const [method, path, body] of [
        ['POST', 'link', {}],
        ['POST', 'reset-mfa', {}],
        ['PATCH', '', { disabled: false }],
        ['DELETE', '', undefined],
      ] as const) {
        const url = `/api/admin/users/${user.id}${path ? `/${path}` : ''}`;
        expect((await api(url, { method, token: user.token, body })).status, `${role} ${method} ${path}`).toBe(403);
      }
    }
  });
});

describe('pending one-time links', () => {
  const pending = async (userId: string) => ({
    reset: await createLink(env.DB, userId, 'reset'),
    passkey: await createLink(env.DB, userId, 'passkey'),
  });

  it('die when the user changes the password', async () => {
    const user = await createUser({ username: 'changer' });
    await run('UPDATE users SET totp_enabled = 1 WHERE id = ?', user.id);
    await login('changer');
    const links = await pending(user.id);
    const body = { key: KEY, newKey: NEW_KEY, newSalt: SALT };
    expect((await api('/api/me/password', { token: user.token, body })).status).toBe(204);
    expect(await linkStatus(links.reset, 'reset')).toBe(410);
    expect(await linkStatus(links.passkey, 'passkey')).toBe(410);
    expect(await count('challenges', user.id)).toBe(0);
  });

  it('die when a reset link is used', async () => {
    const user = await createUser({ username: 'redeemer' });
    const links = await pending(user.id);
    expect((await redeem(links.reset)).status).toBe(204);
    expect(await linkStatus(links.passkey, 'passkey')).toBe(410);
  });

  it('for passkeys die with the second factor, while a password link just sent survives', async () => {
    const manager = await createUser({ username: 'mfa-admin', role: 'admin' });
    const user = await createUser({ username: 'lost-phone' });
    const links = await pending(user.id);
    expect((await api(`/api/admin/users/${user.id}/reset-mfa`, { token: manager.token, body: {} })).status).toBe(204);
    expect(await linkStatus(links.passkey, 'passkey')).toBe(410);
    expect(await linkStatus(links.reset, 'reset')).toBe(204);
  });
});

describe('the first passkey', () => {
  it('comes with recovery codes when there is no authenticator app', async () => {
    const user = await createUser({ username: 'first-key' });
    const first = await registerPasskey(user.token);
    expect(first.status).toBe(200);
    expect(first.body.recoveryCodes).toHaveLength(10);
    expect((await api('/api/me', { token: user.token })).body.recoveryCodesLeft).toBe(10);
    expect((await registerPasskey(user.token)).body.recoveryCodes).toBeUndefined();
  });

  it('keeps the codes of an authenticator app', async () => {
    const user = await createUser({ username: 'has-app' });
    await run('UPDATE users SET totp_enabled = 1 WHERE id = ?', user.id);
    expect((await registerPasskey(user.token)).body.recoveryCodes).toBeUndefined();
  });
});

describe('probing for accounts', () => {
  it('is limited on the registration form', async () => {
    await run("INSERT OR REPLACE INTO settings (key, value) VALUES ('registration', 'open')");
    await createUser({ username: 'known', email: 'known@example.com' });
    const probe = () =>
      api('/web/register', {
        body: { username: 'prober', email: 'known@example.com', key: NEW_KEY, salt: SALT },
        headers: { 'cf-connecting-ip': '203.0.113.20' },
      });
    for (let i = 0; i < 15; i++) expect((await probe()).status).toBe(409);
    expect((await probe()).status).toBe(429);
  });

  it('is limited when changing the e-mail or the username', async () => {
    await createUser({ username: 'taken-name', email: 'taken@example.com' });
    const user = await createUser({ username: 'curious' });
    const probe = (path: string, body: object) => api(path, { token: user.token, body: { key: KEY, ...body } });
    for (let i = 0; i < 10; i++) {
      const response = i % 2 ? probe('/api/me/email', { email: 'taken@example.com' }) : probe('/api/me/username', { username: 'taken-name' });
      expect((await response).status).toBe(409);
    }
    expect((await probe('/api/me/email', { email: 'taken@example.com' })).status).toBe(429);
  });
});

describe('parallel guesses', () => {
  it('cannot all pass the same attempt count', async () => {
    await createUser({ username: 'hammered' });
    const statuses = await Promise.all(Array.from({ length: 20 }, async () => (await login('hammered', NEW_KEY)).status));
    expect(statuses.filter((status) => status === 401)).toHaveLength(8);
    expect(statuses.filter((status) => status === 429)).toHaveLength(12);
  });

  it('do not count the ones that succeed', async () => {
    await createUser({ username: 'regular' });
    for (let i = 0; i < 12; i++) expect((await login('regular')).status).toBe(200);
  });
});

describe('a code from the authenticator app', () => {
  it('signs in only once', async () => {
    const user = await createUser({ username: 'watched' });
    const secret = newTotpSecret();
    await run('UPDATE users SET totp_enabled = 1, totp_secret = ? WHERE id = ?', secret, user.id);
    const code = await hotp(secret, Math.floor(Date.now() / 30_000));
    const signIn = async () => api('/web/mfa', { body: { ticket: (await login('watched')).body.mfa.ticket, code } });
    expect((await signIn()).status).toBe(200);
    expect((await signIn()).body).toEqual({ error: 'invalid_code' });
  });
});

describe('a disabled account', () => {
  it('gets no session from a sign-in that was half way', async () => {
    const user = await createUser({ username: 'leaving' });
    const { code } = (await login('leaving')).body;
    await run('UPDATE users SET disabled = 1 WHERE id = ?', user.id);
    expect((await exchange(code)).status).toBe(401);
  });

  it('does not count as a friend request waiting', async () => {
    const user = await createUser({ username: 'asked' });
    const other = await createUser({ username: 'asker' });
    await api(`/api/friends/${user.id}`, { method: 'POST', token: other.token });
    await run('UPDATE users SET disabled = 1 WHERE id = ?', other.id);
    expect((await api('/api/me', { token: user.token })).body.pendingRequests).toBe(0);
  });
});
