import { describe, expect, it } from 'vitest';
import { api, createUser, KEY, login, SALT } from './helpers';

const ROLES = ['root', 'admin', 'editor', 'member'] as const;

const routes = (id: string) =>
  [
    ['GET', '/api/admin/users', undefined],
    ['POST', '/api/admin/users', { username: `n${id.slice(0, 8)}`, email: `n${id.slice(0, 8)}@example.com`, role: 'member' }],
    ['PATCH', `/api/admin/users/${id}`, { role: 'editor' }],
    ['POST', `/api/admin/users/${id}/link`, {}],
    ['POST', `/api/admin/users/${id}/reset-mfa`, {}],
    ['PUT', '/api/admin/settings', { registrationOpen: false }],
    ['DELETE', `/api/admin/users/${id}`, undefined],
  ] as const;

const everyone = async () => {
  const users: Record<string, Awaited<ReturnType<typeof createUser>>> = {};
  for (const role of ROLES) users[role] = await createUser({ username: `the-${role}`, role });
  return users;
};

describe('role matrix', () => {
  it('lets only root and admins manage users', async () => {
    const users = await everyone();
    for (const actor of ROLES) {
      const target = await createUser({ role: 'member' });
      for (const [method, path, body] of routes(target.id)) {
        const { status } = await api(path, { method, token: users[actor]!.token, body });
        const label = `${actor} ${method} ${path}`;
        if (actor === 'root' || actor === 'admin') expect(status, label).toBeLessThan(300);
        else expect(status, label).toBe(403);
      }
    }
    const root = users.root!;
    for (const [method, path, body] of routes(root.id).filter(([, path]) => path.includes(root.id))) {
      const result = await api(path, { method, token: users.admin!.token, body });
      expect([result.status, result.body], `admin ${method} root`).toEqual([403, { error: 'forbidden' }]);
    }
    expect((await api(`/api/admin/users/${root.id}`, { method: 'DELETE', token: root.token })).status).toBe(403);
    const promote = await api(`/api/admin/users/${users.editor!.id}`, { method: 'PATCH', token: users.admin!.token, body: { role: 'root' } });
    expect(promote.body).toEqual({ error: 'invalid_role' });
  });
});

describe('user management', () => {
  it('invites a user who is pending until the link is used', async () => {
    const admin = await createUser({ role: 'admin' });
    const made = await api('/api/admin/users', { token: admin.token, body: { username: 'guest1', email: 'guest1@example.com', role: 'editor' } });
    expect(made.body.link).toMatch(/^https:\/\/crows\.birblabs\.com\/invite#[\w-]{43}$/);
    const list = await api('/api/admin/users', { token: admin.token });
    const row = list.body.users.find((user: { username: string }) => user.username === 'guest1');
    expect(row).toMatchObject({ role: 'editor', pending: true, disabled: false, lastLoginAt: null });
    expect(list.body.registrationOpen).toBe(false);
    const again = await api(`/api/admin/users/${made.body.id}/link`, { method: 'POST', token: admin.token });
    expect(again.body.kind).toBe('invite');
    const token = again.body.link.split('#')[1];
    await api('/web/link', { body: { token, key: KEY, salt: SALT } });
    const reset = await api(`/api/admin/users/${made.body.id}/link`, { method: 'POST', token: admin.token });
    expect(reset.body).toMatchObject({ kind: 'reset', link: expect.stringContaining('/reset#') });
    const taken = await api('/api/admin/users', { token: admin.token, body: { username: 'GUEST1', email: 'z@example.com', role: 'member' } });
    expect([taken.status, taken.body]).toEqual([409, { error: 'username_taken' }]);
  });

  it('cuts off disabled and deleted users', async () => {
    const admin = await createUser({ role: 'admin' });
    const target = await createUser({ username: 'target' });
    await api(`/api/admin/users/${target.id}`, { method: 'PATCH', token: admin.token, body: { disabled: true } });
    expect((await api('/api/me', { token: target.token })).status).toBe(401);
    expect((await login('target')).status).toBe(401);
    await api(`/api/admin/users/${target.id}`, { method: 'PATCH', token: admin.token, body: { disabled: false } });
    expect((await api('/api/me', { token: target.token })).status).toBe(401);
    await api(`/api/admin/users/${target.id}`, { method: 'DELETE', token: admin.token });
    expect((await api(`/api/admin/users/${target.id}/link`, { method: 'POST', token: admin.token })).status).toBe(404);
  });

  it('opens registration', async () => {
    const admin = await createUser({ role: 'admin' });
    await api('/api/admin/settings', { method: 'PUT', token: admin.token, body: { registrationOpen: true } });
    expect((await api('/api/info')).body.registrationOpen).toBe(true);
  });
});
