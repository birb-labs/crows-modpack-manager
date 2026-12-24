import type { Context, MiddlewareHandler } from 'hono';
import { verifyKey } from './crypto';
import { checkRate, recordAttempt } from './ratelimit';
import type { AppEnv } from './types';
import { ApiError, now, randomToken, sha256 } from './util';

const DAY = 86_400_000;
const TTL = 90 * DAY;
const TOUCH_AFTER = 60 * 60_000;

export const startSession = async (db: D1Database, userId: string, device: string) => {
  const token = randomToken();
  await db.batch([
    db.prepare('INSERT INTO sessions (id, user_id, device, created_at, last_used_at, expires_at) VALUES (?, ?, ?, ?, ?, ?)')
      .bind(await sha256(token), userId, device.slice(0, 80), now(), now(), now() + TTL),
    db.prepare('UPDATE users SET last_login_at = ? WHERE id = ?').bind(now(), userId),
    db.prepare('DELETE FROM sessions WHERE expires_at < ?').bind(now()),
  ]);
  return token;
};

export const requireAuth: MiddlewareHandler<AppEnv> = async (c, next) => {
  const token = c.req.header('authorization')?.match(/^Bearer\s+(\S+)$/i)?.[1];
  if (!token) throw new ApiError(401, 'unauthorized');
  const id = await sha256(token);
  const row = await c.env.DB.prepare(
    'SELECT s.user_id, s.expires_at, s.last_used_at, u.disabled FROM sessions s JOIN users u ON u.id = s.user_id WHERE s.id = ?',
  )
    .bind(id)
    .first<{ user_id: string; expires_at: number; last_used_at: number; disabled: number }>();
  if (!row || row.disabled || row.expires_at < now()) throw new ApiError(401, 'unauthorized');
  const renew = row.expires_at - now() < TTL / 2;
  if (renew || now() - row.last_used_at > TOUCH_AFTER) {
    await c.env.DB.prepare('UPDATE sessions SET last_used_at = ?, expires_at = ? WHERE id = ?')
      .bind(now(), renew ? now() + TTL : row.expires_at, id)
      .run();
  }
  c.set('userId', row.user_id);
  c.set('sessionId', id);
  await next();
};

export const requirePassword = async (c: Context<AppEnv>, key: string) => {
  const attempts = [`password:${c.var.userId}`];
  await checkRate(c.env.DB, attempts);
  const row = await c.env.DB.prepare('SELECT password_hash FROM users WHERE id = ?').bind(c.var.userId).first<{ password_hash: string }>();
  if (!(await verifyKey(c.env.PEPPER, key, row!.password_hash))) {
    await recordAttempt(c.env.DB, attempts);
    throw new ApiError(403, 'wrong_password');
  }
};
