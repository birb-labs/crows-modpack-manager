import { describe, expect, it } from 'vitest';
import { hotp } from '../src/crypto';
import { api, createUser, exchange, KEY, login, run } from './helpers';

const WRONG = 'x'.repeat(43);
const totp = (secret: string) => hotp(secret, Math.floor(Date.now() / 30_000));

const enrolled = async (username: string) => {
  const user = await createUser({ username });
  const { body: setup } = await api('/api/me/totp/setup', { token: user.token, body: { key: KEY } });
  const { body } = await api('/api/me/totp/enable', { token: user.token, body: { code: await totp(setup.secret) } });
  return { ...user, secret: setup.secret as string, codes: body.recoveryCodes as string[] };
};

const ticket = async (username: string) => (await login(username)).body.mfa.ticket as string;

describe('TOTP', () => {
  it('is set up with the password and a first code', async () => {
    const user = await createUser({ username: 'setup' });
    expect((await api('/api/me/totp/setup', { token: user.token, body: { key: WRONG } })).body).toEqual({ error: 'wrong_password' });
    const { body } = await api('/api/me/totp/setup', { token: user.token, body: { key: KEY } });
    expect(body.uri).toContain(`secret=${body.secret}`);
    expect((await api('/api/me/totp/enable', { token: user.token, body: { code: '000000x' } })).body).toEqual({ error: 'invalid_code' });
    const enabled = await api('/api/me/totp/enable', { token: user.token, body: { code: await totp(body.secret) } });
    expect(enabled.body.recoveryCodes).toHaveLength(10);
    const me = await api('/api/me', { token: user.token });
    expect([me.body.totp, me.body.recoveryCodesLeft]).toEqual([true, 10]);
    expect((await api('/api/me/totp/setup', { token: user.token, body: { key: KEY } })).status).toBe(409);
  });

  it('is demanded after the password', async () => {
    const user = await enrolled('second');
    const { body } = await login('second');
    expect(body).toEqual({ mfa: { ticket: expect.any(String), totp: true, passkey: false } });
    const done = await api('/web/mfa', { body: { ticket: body.mfa.ticket, code: await totp(user.secret) } });
    expect((await exchange(done.body.code)).body.account.username).toBe('second');
    const again = await api('/web/mfa', { body: { ticket: body.mfa.ticket, code: await totp(user.secret) } });
    expect(again.body).toEqual({ error: 'login_expired' });
  });

  it('accepts each recovery code once', async () => {
    const user = await enrolled('recover');
    const use = async () => api('/web/mfa', { body: { ticket: await ticket('recover'), recovery: user.codes[0]!.toLowerCase() } });
    expect((await use()).status).toBe(200);
    expect((await use()).body).toEqual({ error: 'invalid_code' });
  });

  it('expires the ticket and limits wrong codes', async () => {
    await enrolled('slow');
    const old = await ticket('slow');
    await run('UPDATE challenges SET expires_at = ?', Date.now() - 1);
    expect((await api('/web/mfa', { body: { ticket: old, code: '123456' } })).body).toEqual({ error: 'login_expired' });
    const fresh = await ticket('slow');
    for (let i = 0; i < 8; i++) expect((await api('/web/mfa', { body: { ticket: fresh, code: 'nope' } })).status).toBe(401);
    expect((await api('/web/mfa', { body: { ticket: fresh, code: 'nope' } })).status).toBe(429);
  });

  it('is removed with the password, together with its recovery codes', async () => {
    const user = await enrolled('leaving');
    expect((await api('/api/me/totp/disable', { token: user.token, body: { key: WRONG } })).status).toBe(403);
    expect((await api('/api/me/totp/disable', { token: user.token, body: { key: KEY } })).status).toBe(204);
    expect((await login('leaving')).body.code).toEqual(expect.any(String));
    expect((await api('/api/me', { token: user.token })).body.recoveryCodesLeft).toBe(0);
    expect((await api('/api/me/recovery', { token: user.token, body: { key: KEY } })).body).toEqual({ error: 'mfa_disabled' });
  });
});
