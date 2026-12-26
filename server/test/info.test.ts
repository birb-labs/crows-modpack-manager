import { env } from 'cloudflare:workers';
import { describe, expect, it } from 'vitest';
import { api, createUser } from './helpers';

describe('server info', () => {
  it('describes the server', async () => {
    const { status, body } = await api('/api/info');
    expect(status).toBe(200);
    expect(body).toEqual({ name: 'Birb Labs', api: 1, registrationOpen: false, curseforge: true });
  });

  it('answers unknown routes with a JSON error', async () => {
    const { status, body } = await api('/api/nope');
    expect(status).toBe(404);
    expect(body).toEqual({ error: 'not_found' });
  });
});

describe('root account', () => {
  it('is unique and cannot be removed, demoted or disabled', async () => {
    const root = await createUser({ username: 'root', role: 'root' });
    const member = await createUser({ username: 'member' });
    await expect(createUser({ username: 'root2', role: 'root' })).rejects.toThrow(/only one root/);
    const run = (sql: string, id: string) => env.DB.prepare(sql).bind(id).run();
    await expect(run('DELETE FROM users WHERE id = ?', root.id)).rejects.toThrow(/root/);
    await expect(run("UPDATE users SET role = 'admin' WHERE id = ?", root.id)).rejects.toThrow(/root/);
    await expect(run('UPDATE users SET disabled = 1 WHERE id = ?', root.id)).rejects.toThrow(/root/);
    await expect(run("UPDATE users SET role = 'root' WHERE id = ?", member.id)).rejects.toThrow(/only one root/);
  });
});
