import { afterEach, describe, expect, it } from 'vitest';
import { hotp } from '../src/crypto';
import { api, createUser, KEY, run } from './helpers';

const totp = (secret: string) => hotp(secret, Math.floor(Date.now() / 30_000));
const REFUSED = [403, { error: 'mfa_required' }];

const addPasskey = (userId: string, id: string) =>
  run("INSERT INTO passkeys (id, user_id, name, public_key, counter, transports, created_at) VALUES (?, ?, 'Key', 'x', 0, '[]', 0)", id, userId);

const secured = async (role: string) => {
  const user = await createUser({ role });
  const { body } = await api('/api/me/totp/setup', { token: user.token, body: { key: KEY } });
  await api('/api/me/totp/enable', { token: user.token, body: { code: await totp(body.secret) } });
  return user;
};

const demand = (token: string, requireMfa: boolean) =>
  api('/api/admin/settings', { method: 'PUT', token, body: { requireMfa } });

const answer = async (path: string, token: string, options: { method?: string; body?: unknown } = {}) => {
  const { status, body } = await api(path, { token, ...options });
  return [status, body];
};

describe('requiring two-step verification', () => {
  afterEach(() => run("DELETE FROM settings WHERE key = 'require_mfa'"));

  it('can only be turned on by a manager who has it', async () => {
    const admin = await createUser({ role: 'admin' });
    expect(await answer('/api/admin/settings', admin.token, { method: 'PUT', body: { requireMfa: true } })).toEqual([409, { error: 'mfa_disabled' }]);
    const member = await secured('member');
    expect((await demand(member.token, true)).status).toBe(403);
    const root = await secured('admin');
    expect((await demand(root.token, true)).status).toBe(204);
    expect((await api('/api/admin/users', { token: root.token })).body).toMatchObject({ requireMfa: true, registrationOpen: false });
    expect((await demand(root.token, false)).status).toBe(204);
    expect((await api('/api/admin/users', { token: root.token })).body.requireMfa).toBe(false);
  });

  it('takes a passkey as well as a code', async () => {
    const admin = await createUser({ role: 'admin' });
    await addPasskey(admin.id, 'k1');
    expect((await demand(admin.token, true)).status).toBe(204);
    expect((await api('/api/friends', { token: admin.token })).status).toBe(200);
  });

  it('leaves an account without it only the way to set it up', async () => {
    const root = await secured('admin');
    const member = await createUser();
    expect((await api('/api/me', { token: member.token })).body.mfaRequired).toBe(false);
    await demand(root.token, true);

    expect(await answer('/api/friends', member.token)).toEqual(REFUSED);
    expect(await answer('/api/me/sessions', member.token)).toEqual(REFUSED);
    expect(await answer('/api/curseforge/mods/1', member.token)).toEqual(REFUSED);
    expect(await answer('/api/me/profile', member.token, { method: 'PATCH', body: { profile: {} } })).toEqual(REFUSED);
    expect(await answer('/api/me/password', member.token, { body: {} })).toEqual(REFUSED);
    const admin = await createUser({ role: 'admin' });
    expect(await answer('/api/admin/users', admin.token)).toEqual(REFUSED);

    const me = await api('/api/me', { token: member.token });
    expect([me.status, me.body.mfaRequired]).toEqual([200, true]);
    expect((await api('/api/me/passkeys/link', { token: member.token, body: { key: KEY } })).status).toBe(200);
    const setup = await api('/api/me/totp/setup', { token: member.token, body: { key: KEY } });
    expect((await api('/api/me/totp/enable', { token: member.token, body: { code: await totp(setup.body.secret) } })).status).toBe(200);
    expect((await api('/api/friends', { token: member.token })).status).toBe(200);
    expect((await api('/api/me/recovery', { token: member.token, body: { key: KEY } })).status).toBe(200);
  });

  it('still lets that account sign out or go away', async () => {
    const root = await secured('admin');
    await demand(root.token, true);
    const leaving = await createUser();
    expect((await api('/api/logout', { method: 'POST', token: leaving.token })).status).toBeLessThan(300);
    const gone = await createUser();
    expect((await api('/api/me/delete', { token: gone.token, body: { key: KEY } })).status).toBeLessThan(300);
  });

  it('does not let the last way of verifying be removed', async () => {
    const root = await secured('admin');
    await demand(root.token, true);
    const disable = () => answer('/api/me/totp/disable', root.token, { body: { key: KEY } });
    expect(await disable()).toEqual(REFUSED);

    await addPasskey(root.id, 'k2');
    expect((await disable())[0]).toBe(204);
    expect(await answer('/api/me/passkeys/k2/delete', root.token, { body: { key: KEY } })).toEqual(REFUSED);

    await addPasskey(root.id, 'k3');
    expect((await api('/api/me/passkeys/k2/delete', { token: root.token, body: { key: KEY } })).status).toBe(204);
    await demand(root.token, false);
    expect((await api('/api/me/passkeys/k3/delete', { token: root.token, body: { key: KEY } })).status).toBe(204);
  });
});
