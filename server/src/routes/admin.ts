import { Hono, type Context, type MiddlewareHandler } from 'hono';
import { createLink } from '../links';
import { clearMfa } from '../mfa';
import { requireAuth } from '../session';
import { registrationOpen, setRegistration } from '../settings';
import type { AppEnv } from '../types';
import { loadUser } from '../users';
import { assertAvailable, assertEmail, assertUsername } from '../validate';
import { ApiError, now, readBody, uid } from '../util';

const ASSIGNABLE = ['admin', 'editor', 'member'];

const assertRole = (role: unknown) => {
  if (!ASSIGNABLE.includes(role as string)) throw new ApiError(400, 'invalid_role');
  return role as string;
};

const requireManager: MiddlewareHandler<AppEnv> = async (c, next) => {
  const { role } = await loadUser(c.env.DB, c.var.userId);
  if (role !== 'root' && role !== 'admin') throw new ApiError(403, 'forbidden');
  await next();
};

const target = async (c: Context<AppEnv>) => {
  const user = await loadUser(c.env.DB, c.req.param('id')!);
  if (user.role === 'root' && user.id !== c.var.userId) throw new ApiError(403, 'forbidden');
  return user;
};

const linkUrl = async (c: Context<AppEnv>, userId: string, kind: 'invite' | 'reset') =>
  `${c.env.SITE_ORIGIN}/${kind}#${await createLink(c.env.DB, userId, kind)}`;

export const admin = new Hono<AppEnv>();

admin.use('/admin/*', requireAuth, requireManager);

admin.get('/admin/users', async (c) => {
  const { results } = await c.env.DB.prepare(
    'SELECT id, username, email, role, disabled, password_hash IS NULL AS pending, last_login_at AS lastLoginAt FROM users ORDER BY username',
  ).all<{ disabled: number; pending: number }>();
  return c.json({
    users: results.map((user) => ({ ...user, disabled: !!user.disabled, pending: !!user.pending })),
    registrationOpen: await registrationOpen(c.env.DB),
  });
});

admin.post('/admin/users', async (c) => {
  const body = await readBody(c.req);
  const username = body.text('username').trim();
  const email = body.text('email').trim();
  const role = assertRole(body.raw.role);
  assertUsername(username);
  assertEmail(email);
  await assertAvailable(c.env.DB, { username, email });
  const id = uid();
  await c.env.DB.prepare('INSERT INTO users (id, username, email, role, created_at) VALUES (?, ?, ?, ?, ?)')
    .bind(id, username, email, role, now())
    .run();
  return c.json({ id, link: await linkUrl(c, id, 'invite') }, 201);
});

admin.patch('/admin/users/:id', async (c) => {
  const user = await target(c);
  if (user.role === 'root') throw new ApiError(403, 'forbidden');
  const { role, disabled } = (await readBody(c.req)).raw;
  const statements = [];
  if (role !== undefined) {
    statements.push(c.env.DB.prepare('UPDATE users SET role = ? WHERE id = ?').bind(assertRole(role), user.id));
  }
  if (typeof disabled === 'boolean') {
    statements.push(c.env.DB.prepare('UPDATE users SET disabled = ? WHERE id = ?').bind(disabled ? 1 : 0, user.id));
    if (disabled) statements.push(c.env.DB.prepare('DELETE FROM sessions WHERE user_id = ?').bind(user.id));
  }
  if (statements.length) await c.env.DB.batch(statements);
  return c.body(null, 204);
});

admin.delete('/admin/users/:id', async (c) => {
  const user = await target(c);
  if (user.role === 'root') throw new ApiError(403, 'forbidden');
  await c.env.DB.prepare('DELETE FROM users WHERE id = ?').bind(user.id).run();
  return c.body(null, 204);
});

admin.post('/admin/users/:id/link', async (c) => {
  const user = await target(c);
  const kind = user.password_hash ? 'reset' : 'invite';
  return c.json({ link: await linkUrl(c, user.id, kind), kind });
});

admin.post('/admin/users/:id/reset-mfa', async (c) => {
  await clearMfa(c.env.DB, (await target(c)).id);
  return c.body(null, 204);
});

admin.put('/admin/settings', async (c) => {
  const open = (await readBody(c.req)).raw.registrationOpen;
  if (typeof open !== 'boolean') throw new ApiError(400, 'invalid_request');
  await setRegistration(c.env.DB, open);
  return c.body(null, 204);
});
