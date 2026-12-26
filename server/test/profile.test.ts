import { env, exports } from 'cloudflare:workers';
import { describe, expect, it } from 'vitest';
import { api, createUser, KEY, login, SALT } from './helpers';

const WRONG = 'x'.repeat(43);

const befriend = async (a: { id: string; token: string }, b: { id: string; token: string }) => {
  await api(`/api/friends/${b.id}`, { method: 'POST', token: a.token });
  await api(`/api/friends/${a.id}`, { method: 'POST', token: b.token });
};

const patch = (token: string, body: unknown) => api('/api/me/profile', { method: 'PATCH', token, body });

const png = (width: number, height: number, size = 100) => {
  const bytes = new Uint8Array(size);
  bytes.set([137, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 13, 73, 72, 68, 82]);
  const view = new DataView(bytes.buffer);
  view.setUint32(16, width);
  view.setUint32(20, height);
  return bytes;
};

describe('profile visibility', () => {
  it('shows each field only to who its owner allows', async () => {
    const owner = await createUser({ username: 'owner' });
    const friend = await createUser();
    const stranger = await createUser();
    await befriend(owner, friend);
    const saved = await patch(owner.token, {
      bio: ' hi ', firstName: 'Ana', phone: '+55 85 9999', country: 'BR', visibility: { firstName: 'friends' },
    });
    expect(saved.status).toBe(204);

    const seenBy = async (token: string) => (await api(`/api/users/${owner.id}`, { token })).body;
    const outside = await seenBy(stranger.token);
    expect(outside.profile).toMatchObject({ bio: 'hi', country: 'BR', firstName: '', phone: '' });
    expect(outside.person).toEqual({ id: owner.id, username: 'owner', role: 'member', avatarVersion: null });
    expect((await seenBy(friend.token)).profile).toMatchObject({ firstName: 'Ana', phone: '' });
    expect((await seenBy(owner.token)).profile.phone).toBe('+55 85 9999');
    for (const body of [outside, await seenBy(friend.token)]) expect(JSON.stringify(body)).not.toContain('@');
  });

  it('takes a long bio, named genders and state codes', async () => {
    const user = await createUser();
    const profile = { bio: 'x'.repeat(4000), pronouns: 'x'.repeat(100), gender: 'x'.repeat(100), state: 'BR-SP', phone: '+55 11 91234-5678' };
    expect((await patch(user.token, profile)).status).toBe(204);
  });

  it('refuses invalid fields', async () => {
    const user = await createUser();
    for (const [body, error] of [
      [{ bio: 'x'.repeat(4001) }, 'invalid_bio'],
      [{ country: 'Brazil' }, 'invalid_country'],
      [{ phone: 'call me' }, 'invalid_phone'],
      [{ pronouns: 'x'.repeat(101) }, 'invalid_pronouns'],
      [{ gender: 'x'.repeat(101) }, 'invalid_gender'],
      [{ visibility: { bio: 'nobody' } }, 'invalid_visibility'],
      [{ visibility: { email: 'all' } }, 'invalid_visibility'],
    ] as const) {
      expect((await patch(user.token, body)).body).toEqual({ error });
    }
  });
});

describe('avatar', () => {
  it('accepts a small square PNG and hides it when asked', async () => {
    const owner = await createUser();
    const other = await createUser();
    const put = (bytes: Uint8Array) => api('/api/me/avatar', { method: 'PUT', token: owner.token, body: bytes });
    for (const bytes of [new Uint8Array(100), png(64, 32), png(512, 512), png(256, 256, 300_001)]) {
      expect((await put(bytes)).body).toEqual({ error: 'invalid_avatar' });
    }
    expect((await put(png(256, 256))).status).toBe(204);
    const read = () => api(`/api/users/${owner.id}/avatar`, { token: other.token });
    const shown = await read();
    expect([shown.status, shown.headers.get('content-type')]).toEqual([200, 'image/png']);
    expect((await api(`/api/users/${owner.id}`, { token: other.token })).body.person.avatarVersion).toEqual(expect.any(String));
    await patch(owner.token, { visibility: { avatar: 'me' } });
    expect((await read()).status).toBe(404);
    await api('/api/me/avatar', { method: 'DELETE', token: owner.token });
    expect((await api('/api/me', { token: owner.token })).body.avatarVersion).toBeNull();
  });
});

describe('avatar storage', () => {
  // D1 moves a blob as an array of numbers, which does not fit the CPU time of the free plan
  it('keeps the picture as text and returns the same bytes', async () => {
    const owner = await createUser();
    const bytes = png(256, 256, 200_000).map((byte, i) => (i < 24 ? byte : (i * 31) % 256));
    expect((await api('/api/me/avatar', { method: 'PUT', token: owner.token, body: bytes })).status).toBe(204);
    expect(await env.DB.prepare('SELECT typeof(avatar) AS type FROM users WHERE id = ?').bind(owner.id).first('type')).toBe('text');
    const shown = await exports.default.fetch(`https://crows.birblabs.com/api/users/${owner.id}/avatar`, {
      headers: { authorization: `Bearer ${owner.token}` },
    });
    expect(new Uint8Array(await shown.arrayBuffer())).toEqual(bytes);
  });
});

describe('own account', () => {
  it('changes the username only to a free one', async () => {
    const user = await createUser({ username: 'alice' });
    await createUser({ username: 'bob' });
    const rename = (username: string, key = KEY) => api('/api/me/username', { token: user.token, body: { key, username } });
    expect((await rename('carol', WRONG)).body).toEqual({ error: 'wrong_password' });
    expect((await rename('BOB')).body).toEqual({ error: 'username_taken' });
    expect((await rename('a b')).body).toEqual({ error: 'invalid_username' });
    expect((await rename('Alice')).status).toBe(204);
    expect((await rename('carol')).status).toBe(204);
    expect((await createUser({ username: 'alice', email: 'second@example.com' })).username).toBe('alice');
    expect((await login('carol')).status).toBe(200);
  });

  it('changes the email only to a free one', async () => {
    const user = await createUser({ username: 'mail' });
    await createUser({ username: 'other', email: 'taken@example.com' });
    const change = (email: string) => api('/api/me/email', { token: user.token, body: { key: KEY, email } });
    expect((await change('Taken@example.com')).body).toEqual({ error: 'email_taken' });
    expect((await change('new@example.com')).status).toBe(204);
    expect((await api('/api/me', { token: user.token })).body.email).toBe('new@example.com');
  });

  it('changes the password and ends the other sessions', async () => {
    const user = await createUser({ username: 'rotate' });
    const second = (await api('/api/token', { body: { code: (await login('rotate')).body.code, verifier: 'v'.repeat(43) } })).body.token;
    const sessions = await api('/api/me/sessions', { token: user.token });
    expect(sessions.body.map((session: { current: boolean }) => session.current).sort()).toEqual([false, true]);
    const newKey = 'n'.repeat(43);
    expect((await api('/api/me/password', { token: user.token, body: { key: KEY, newKey: 'short', newSalt: SALT } })).body).toEqual({
      error: 'invalid_password',
    });
    expect((await api('/api/me/password', { token: user.token, body: { key: KEY, newKey, newSalt: SALT } })).status).toBe(204);
    expect((await api('/api/me', { token: user.token })).body.passwordChangedAt).toBeGreaterThan(0);
    expect((await api('/api/me', { token: second })).status).toBe(401);
    expect((await login('rotate', newKey)).status).toBe(200);
    expect((await login('rotate')).status).toBe(401);
  });

  it('ends one session by id', async () => {
    const user = await createUser();
    const [session] = (await api('/api/me/sessions', { token: user.token })).body;
    expect((await api(`/api/me/sessions/${session.id}`, { method: 'DELETE', token: user.token })).status).toBe(204);
    expect((await api('/api/me', { token: user.token })).status).toBe(401);
  });

  it('can be deleted by its owner, except the root', async () => {
    const root = await createUser({ username: 'boss', role: 'root' });
    const member = await createUser({ username: 'leaver' });
    const friend = await createUser();
    await befriend(member, friend);
    const remove = (token: string, key = KEY) => api('/api/me/delete', { token, body: { key } });
    expect((await remove(member.token, WRONG)).status).toBe(403);
    expect((await remove(root.token)).body).toEqual({ error: 'forbidden' });
    expect((await remove(member.token)).status).toBe(204);
    expect((await api('/api/me', { token: member.token })).status).toBe(401);
    expect((await api('/api/friends', { token: friend.token })).body.friends).toEqual([]);
  });
});
