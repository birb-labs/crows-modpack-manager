import { describe, expect, it } from 'vitest';
import { createLink } from '../src/links';
import { env } from 'cloudflare:workers';
import { api, createUser, login, run, SALT } from './helpers';

const NEW_KEY = 'n'.repeat(43);
const redeem = (token: string, key = NEW_KEY, salt = SALT) => api('/web/link', { body: { token, key, salt } });
const register = (username: string, email: string, ip?: string) =>
  api('/web/register', { body: { username, email, key: NEW_KEY, salt: SALT }, headers: ip ? { 'cf-connecting-ip': ip } : {} });
const open = () => run("INSERT OR REPLACE INTO settings (key, value) VALUES ('registration', 'open')");

describe('invite and reset links', () => {
  it('sets the password once and ends old sessions', async () => {
    const user = await createUser({ username: 'invitee', key: null });
    const token = await createLink(env.DB, user.id, 'invite');
    expect((await redeem(token, 'short')).body).toEqual({ error: 'invalid_password' });
    expect((await redeem(token, NEW_KEY, 'bad salt')).body).toEqual({ error: 'invalid_password' });
    expect((await redeem(token)).status).toBe(204);
    expect((await login('invitee', NEW_KEY)).status).toBe(200);
    expect((await redeem(token)).body).toEqual({ error: 'link_expired' });
    expect((await api('/api/me', { token: user.token })).status).toBe(401);
  });

  it('expires invites after 7 days and resets after 24 hours', async () => {
    const user = await createUser({ username: 'expiring' });
    for (const [kind, days] of [['invite', 7], ['reset', 1]] as const) {
      const token = await createLink(env.DB, user.id, kind);
      const row = await env.DB.prepare('SELECT expires_at FROM links WHERE user_id = ? AND kind = ?').bind(user.id, kind).first<{ expires_at: number }>();
      expect(Math.round((row!.expires_at - Date.now()) / 86_400_000)).toBe(days);
      await run('UPDATE links SET expires_at = ? WHERE user_id = ?', Date.now() - 1, user.id);
      expect((await redeem(token)).status).toBe(410);
    }
  });

  it('limits guessing', async () => {
    const headers = { 'cf-connecting-ip': '203.0.113.9' };
    const guess = () => api('/web/link', { body: { token: 'guess', key: NEW_KEY, salt: SALT }, headers });
    for (let i = 0; i < 20; i++) expect((await guess()).status).toBe(410);
    expect((await guess()).status).toBe(429);
  });
});

describe('registration', () => {
  it('is closed by default', async () => {
    expect((await register('newbie', 'newbie@example.com')).body).toEqual({ error: 'registration_closed' });
  });

  it('creates a member when open', async () => {
    await open();
    expect((await register('newbie', 'newbie@example.com')).status).toBe(201);
    const { body } = await login('newbie', NEW_KEY);
    expect(body.code).toEqual(expect.any(String));
    expect((await register('NEWBIE', 'other@example.com')).body).toEqual({ error: 'username_taken' });
    expect((await register('other', 'Newbie@Example.com')).body).toEqual({ error: 'email_taken' });
    expect((await register('no', 'x@example.com')).body).toEqual({ error: 'invalid_username' });
    expect((await register('valid', 'not-an-email')).body).toEqual({ error: 'invalid_email' });
  });

  it('limits one address to 5 accounts an hour', async () => {
    await open();
    for (let i = 0; i < 5; i++) expect((await register(`bulk${i}`, `bulk${i}@example.com`, '203.0.113.10')).status).toBe(201);
    expect((await register('bulk5', 'bulk5@example.com', '203.0.113.10')).status).toBe(429);
  });
});
