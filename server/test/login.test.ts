import { env } from 'cloudflare:workers';
import { describe, expect, it } from 'vitest';
import { api, createUser, exchange, login, run, SALT, KEY } from './helpers';

const DAY = 86_400_000;

describe('prelogin', () => {
  const salt = async (identifier: string) => (await api('/web/prelogin', { body: { identifier } })).body;

  it('returns the account salt and never reveals unknown accounts', async () => {
    await createUser({ username: 'salted', email: 'salted@example.com' });
    expect(await salt('salted')).toEqual({ salt: SALT, iterations: 600_000 });
    expect(await salt(' SALTED@example.com ')).toEqual({ salt: SALT, iterations: 600_000 });
    const ghost = await salt('ghost');
    expect(ghost.salt).toMatch(/^[\w-]{22}$/);
    expect(ghost.iterations).toBe(600_000);
    expect(await salt('ghost')).toEqual(ghost);
  });
});

describe('password login', () => {
  it('signs in by username or email, ignoring case and spaces', async () => {
    await createUser({ username: 'alice', email: 'alice@example.com' });
    for (const identifier of ['  Alice ', 'ALICE@example.com']) {
      const { status, body } = await login(identifier);
      expect(status).toBe(200);
      const session = await exchange(body.code);
      expect(session.status).toBe(200);
      expect(session.body.account.username).toBe('alice');
      const me = await api('/api/me', { token: session.body.token });
      expect(me.body.username).toBe('alice');
    }
  });

  it('describes the account', async () => {
    const user = await createUser({ username: 'fresh' });
    const { body } = await api('/api/me', { token: user.token });
    expect(body).toEqual({
      mfaRequired: false,
      id: user.id,
      username: 'fresh',
      email: 'fresh@example.com',
      role: 'member',
      totp: false,
      recoveryCodesLeft: 0,
      passwordChangedAt: 0,
      passkeys: [],
      profile: { bio: '', gender: '', pronouns: '', phone: '', firstName: '', middleName: '', lastName: '', country: '', state: '' },
      visibility: { avatar: 'all', bio: 'all', gender: 'me', pronouns: 'all', phone: 'me', firstName: 'me', middleName: 'me', lastName: 'me', country: 'all', state: 'all' },
      pendingRequests: 0,
      avatarVersion: null,
      kdf: { salt: SALT, iterations: 600_000 },
    });
  });

  it('accepts a code only once, with the right verifier, for 60 seconds', async () => {
    await createUser({ username: 'coder' });
    const first = (await login('coder')).body.code;
    expect((await exchange(first)).status).toBe(200);
    expect((await exchange(first)).body).toEqual({ error: 'invalid_code' });
    expect((await exchange((await login('coder')).body.code, 'w'.repeat(43))).status).toBe(401);
    const late = (await login('coder')).body.code;
    await run('UPDATE auth_codes SET expires_at = ?', Date.now() - 1);
    expect((await exchange(late)).status).toBe(401);
  });

  it('refuses a malformed challenge', async () => {
    const { status, body } = await api('/web/login', { body: { identifier: 'a', key: KEY, challenge: 'short' } });
    expect(status).toBe(400);
    expect(body).toEqual({ error: 'invalid_challenge' });
  });

  it('gives the same answer for a wrong password, unknown, disabled and invited accounts', async () => {
    await createUser({ username: 'wrongpw' });
    const off = await createUser({ username: 'off' });
    await run('UPDATE users SET disabled = 1 WHERE id = ?', off.id);
    await createUser({ username: 'invited', key: null });
    for (const [identifier, key] of [['wrongpw', 'x'.repeat(43)], ['nobody', KEY], ['off', KEY], ['invited', KEY]] as const) {
      const { status, body } = await login(identifier, key);
      expect(status, identifier).toBe(401);
      expect(body).toEqual({ error: 'invalid_credentials' });
    }
    expect((await api('/api/me', { token: off.token })).status).toBe(401);
  });

  it('locks the account for a while after 8 failures', async () => {
    await createUser({ username: 'locked' });
    for (let i = 0; i < 8; i++) expect((await login('locked', 'x'.repeat(43))).status).toBe(401);
    const { status, body } = await login('locked');
    expect(status).toBe(429);
    expect(body).toEqual({ error: 'rate_limited' });
  });
});

describe('sessions', () => {
  it('ends on logout', async () => {
    const user = await createUser();
    expect((await api('/api/logout', { method: 'POST', token: user.token })).status).toBe(204);
    expect((await api('/api/me', { token: user.token })).body).toEqual({ error: 'unauthorized' });
  });

  it('is renewed past half of its life and dies when expired', async () => {
    const user = await createUser();
    await run('UPDATE sessions SET expires_at = ? WHERE user_id = ?', Date.now() + 10 * DAY, user.id);
    expect((await api('/api/me', { token: user.token })).status).toBe(200);
    const row = await env.DB.prepare('SELECT expires_at FROM sessions WHERE user_id = ?').bind(user.id).first<{ expires_at: number }>();
    expect(row!.expires_at).toBeGreaterThan(Date.now() + 80 * DAY);
    await run('UPDATE sessions SET expires_at = ? WHERE user_id = ?', Date.now() - 1, user.id);
    expect((await api('/api/me', { token: user.token })).status).toBe(401);
  });
});
