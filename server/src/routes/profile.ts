import { Buffer } from 'node:buffer';
import { Hono, type Context } from 'hono';
import { storeKey } from '../crypto';
import { dropPending } from '../links';
import { checkRate, recordAttempt } from '../ratelimit';
import { requireAuth, requirePassword } from '../session';
import type { AppEnv } from '../types';
import { DEFAULT_VISIBILITY, loadUser, TEXT_FIELDS, visibilityOf } from '../users';
import { assertAvailable, assertEmail, assertNewPassword, assertUsername } from '../validate';
import { ApiError, b64url, now, readBody } from '../util';

const MAX_AVATAR_BYTES = 300_000;
const MAX_AVATAR_SIDE = 256;
const PNG_HEADER = [137, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 13, 73, 72, 68, 82];

const upTo = (length: number) => (value: string) => value.length <= length;
const RULES: Record<keyof typeof TEXT_FIELDS, (value: string) => boolean> = {
  bio: upTo(500),
  gender: upTo(40),
  pronouns: upTo(40),
  phone: (value) => /^(\+?[0-9 ()-]{0,30})$/.test(value),
  firstName: upTo(60),
  middleName: upTo(60),
  lastName: upTo(60),
  country: (value) => /^([A-Z]{2})?$/.test(value),
  state: upTo(60),
};

const isSquarePng = (bytes: Uint8Array) => {
  if (bytes.length < 24 || bytes.length > MAX_AVATAR_BYTES || PNG_HEADER.some((byte, i) => bytes[i] !== byte)) return false;
  const view = new DataView(bytes.buffer, bytes.byteOffset);
  const width = view.getUint32(16);
  return width === view.getUint32(20) && width >= 1 && width <= MAX_AVATAR_SIDE;
};

const withPassword = async (c: Context<AppEnv>) => {
  const body = await readBody(c.req);
  await requirePassword(c, body.text('key'));
  return body;
};

// "Already in use" answers reveal who has an account, so asking is limited
const assertFree = async (c: Context<AppEnv>, value: { username?: string; email?: string }) => {
  const attempts = [`rename:${c.var.userId}`];
  await checkRate(c.env.DB, attempts, 10);
  await recordAttempt(c.env.DB, attempts);
  await assertAvailable(c.env.DB, value, c.var.userId);
};

const update = (db: D1Database, column: string, value: unknown, userId: string) =>
  db.prepare(`UPDATE users SET ${column} = ? WHERE id = ?`).bind(value, userId).run();

export const profile = new Hono<AppEnv>();

profile.patch('/me/profile', requireAuth, async (c) => {
  const { raw } = await readBody(c.req);
  const changes: [string, string][] = [];
  for (const [field, column] of Object.entries(TEXT_FIELDS)) {
    if (raw[field] === undefined) continue;
    const value = typeof raw[field] === 'string' ? (raw[field] as string).trim() : null;
    if (value === null || !RULES[field as keyof typeof TEXT_FIELDS](value)) throw new ApiError(400, `invalid_${field}`);
    changes.push([column, value]);
  }
  if (raw.visibility !== undefined) {
    const levels = Object.entries((raw.visibility ?? {}) as Record<string, unknown>);
    if (levels.some(([field, level]) => !(field in DEFAULT_VISIBILITY) || !['all', 'friends', 'me'].includes(level as string))) {
      throw new ApiError(400, 'invalid_visibility');
    }
    const user = await loadUser(c.env.DB, c.var.userId);
    changes.push(['visibility', JSON.stringify({ ...visibilityOf(user), ...Object.fromEntries(levels) })]);
  }
  for (const [column, value] of changes) await update(c.env.DB, column, value, c.var.userId);
  return c.body(null, 204);
});

profile.put('/me/avatar', requireAuth, async (c) => {
  if (Number(c.req.header('content-length') ?? 0) > MAX_AVATAR_BYTES) throw new ApiError(400, 'invalid_avatar');
  const bytes = new Uint8Array(await c.req.arrayBuffer());
  if (!isSquarePng(bytes)) throw new ApiError(400, 'invalid_avatar');
  // Stored as text: D1 moves a blob as an array of numbers, which costs more CPU than the free plan allows
  await c.env.DB.prepare('UPDATE users SET avatar = ?, avatar_version = ? WHERE id = ?')
    .bind(Buffer.from(bytes).toString('base64'), b64url(crypto.getRandomValues(new Uint8Array(6))), c.var.userId)
    .run();
  return c.body(null, 204);
});

profile.delete('/me/avatar', requireAuth, async (c) => {
  await c.env.DB.prepare('UPDATE users SET avatar = NULL, avatar_version = NULL WHERE id = ?').bind(c.var.userId).run();
  return c.body(null, 204);
});

profile.post('/me/username', requireAuth, async (c) => {
  const username = (await withPassword(c)).text('username').trim();
  assertUsername(username);
  await assertFree(c, { username });
  await update(c.env.DB, 'username', username, c.var.userId);
  return c.body(null, 204);
});

profile.post('/me/email', requireAuth, async (c) => {
  const email = (await withPassword(c)).text('email').trim();
  assertEmail(email);
  await assertFree(c, { email });
  await update(c.env.DB, 'email', email, c.var.userId);
  return c.body(null, 204);
});

profile.post('/me/password', requireAuth, async (c) => {
  const body = await withPassword(c);
  const key = body.text('newKey');
  const salt = body.text('newSalt');
  assertNewPassword(key, salt);
  const { userId, sessionId } = c.var;
  await c.env.DB.batch([
    c.env.DB.prepare('UPDATE users SET password_hash = ?, password_changed_at = ? WHERE id = ?')
      .bind(await storeKey(c.env.PEPPER, salt, key), now(), userId),
    c.env.DB.prepare('DELETE FROM sessions WHERE user_id = ? AND id <> ?').bind(userId, sessionId),
    c.env.DB.prepare('DELETE FROM auth_codes WHERE user_id = ?').bind(userId),
    ...dropPending(c.env.DB, userId),
  ]);
  return c.body(null, 204);
});

profile.post('/me/delete', requireAuth, async (c) => {
  await withPassword(c);
  const user = await loadUser(c.env.DB, c.var.userId);
  if (user.role === 'root') throw new ApiError(403, 'forbidden');
  await c.env.DB.prepare('DELETE FROM users WHERE id = ?').bind(user.id).run();
  return c.body(null, 204);
});

profile.get('/me/sessions', requireAuth, async (c) => {
  const { results } = await c.env.DB.prepare(
    'SELECT id, device, created_at AS createdAt, last_used_at AS lastUsedAt FROM sessions WHERE user_id = ? AND expires_at > ? ORDER BY last_used_at DESC',
  )
    .bind(c.var.userId, now())
    .all<{ id: string }>();
  return c.json(results.map((session) => ({ ...session, current: session.id === c.var.sessionId })));
});

profile.delete('/me/sessions/:id', requireAuth, async (c) => {
  await c.env.DB.prepare('DELETE FROM sessions WHERE id = ? AND user_id = ?').bind(c.req.param('id'), c.var.userId).run();
  return c.body(null, 204);
});
