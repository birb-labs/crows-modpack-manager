import { describe, expect, it } from 'vitest';
import { api, createUser, KEY, login, pkce, run } from './helpers';

const WRONG = 'x'.repeat(43);

const linkFor = async (token: string) => {
  const { body } = await api('/api/me/passkeys/link', { token, body: { key: KEY } });
  expect(body.url).toMatch(/^https:\/\/crows\.birblabs\.com\/passkey#[\w-]{43}$/);
  return body.url.split('#')[1] as string;
};

const addPasskey = (userId: string, id: string) =>
  run('INSERT INTO passkeys (id, user_id, name, public_key, created_at) VALUES (?, ?, ?, ?, ?)', id, userId, 'Key', 'AAAA', Date.now());

describe('passkey registration', () => {
  it('needs the password and a fresh link', async () => {
    const user = await createUser({ username: 'keys' });
    expect((await api('/api/me/passkeys/link', { token: user.token, body: { key: WRONG } })).status).toBe(403);
    const link = await linkFor(user.token);
    const { body } = await api('/web/passkey/register/options', { body: { token: link } });
    expect(body.rp.id).toBe('crows.birblabs.com');
    expect(body.user.name).toBe('keys');
    expect(body.authenticatorSelection).toMatchObject({ residentKey: 'required', userVerification: 'required' });
    const bad = await api('/web/passkey/register/verify', { body: { token: link, name: 'Key', response: { id: 'x' } } });
    expect(bad.body).toEqual({ error: 'invalid_passkey' });
    await run("UPDATE links SET expires_at = ? WHERE kind = 'passkey'", Date.now() - 1);
    expect((await api('/web/passkey/register/options', { body: { token: link } })).body).toEqual({ error: 'link_expired' });
  });
});

describe('passkey login', () => {
  it('refuses an unknown credential', async () => {
    const { body } = await api('/web/passkey/login/options', { method: 'POST' });
    expect(body.options.userVerification).toBe('required');
    const result = await api('/web/passkey/login/verify', {
      body: { challengeId: body.challengeId, response: { id: 'unknown' }, challenge: await pkce() },
    });
    expect([result.status, result.body]).toEqual([401, { error: 'invalid_passkey' }]);
  });

  it('is demanded after the password when the account has one', async () => {
    const user = await createUser({ username: 'only-passkey' });
    await addPasskey(user.id, 'cred-1');
    expect((await login('only-passkey')).body).toEqual({ mfa: { ticket: expect.any(String), totp: false, passkey: true } });
  });

  it('can be removed only by its owner', async () => {
    const owner = await createUser();
    const other = await createUser();
    await addPasskey(owner.id, 'cred-2');
    const remove = (token: string, key = KEY) => api('/api/me/passkeys/cred-2/delete', { token, body: { key } });
    expect((await remove(owner.token, WRONG)).status).toBe(403);
    expect((await remove(other.token)).status).toBe(404);
    expect((await remove(owner.token)).status).toBe(204);
    expect((await api('/api/me', { token: owner.token })).body.passkeys).toEqual([]);
  });
});
