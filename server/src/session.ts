import type { Context, MiddlewareHandler } from 'hono';
import { verifyKey } from './crypto';
import { takeAttempt } from './ratelimit';
import type { AppEnv } from './types';
import { ApiError, now, randomToken, sha256 } from './util';

const DAY = 86_400_000;
const TTL = 90 * DAY;
const TOUCH_AFTER = 60 * 60_000;
// What an account still needs while it has to set up two-step verification and has not done it
const ENROLLING = /^\/api\/(logout|me\/(totp\/[^/]+|passkeys(\/.*)?|recovery|delete))$/;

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
    `SELECT s.user_id, s.expires_at, s.last_used_at, u.disabled,
       u.totp_enabled = 0 AND NOT EXISTS (SELECT 1 FROM passkeys p WHERE p.user_id = u.id)
         AND EXISTS (SELECT 1 FROM settings WHERE key = 'require_mfa' AND value = 'on') AS unsecured
     FROM sessions s JOIN users u ON u.id = s.user_id WHERE s.id = ?`,
  )
    .bind(id)
    .first<{ user_id: string; expires_at: number; last_used_at: number; disabled: number; unsecured: number }>();
  if (!row || row.disabled || row.expires_at < now()) throw new ApiError(401, 'unauthorized');
  const renew = row.expires_at - now() < TTL / 2;
  if (renew || now() - row.last_used_at > TOUCH_AFTER) {
    await c.env.DB.prepare('UPDATE sessions SET last_used_at = ?, expires_at = ? WHERE id = ?')
      .bind(now(), renew ? now() + TTL : row.expires_at, id)
      .run();
  }
  const ownData = c.req.method === 'GET' && c.req.path === '/api/me';
  if (row.unsecured && !ownData && !ENROLLING.test(c.req.path)) throw new ApiError(403, 'mfa_required');
  c.set('userId', row.user_id);
  c.set('sessionId', id);
  await next();
};

export const requirePassword = async (c: Context<AppEnv>, key: string) => {
  const refund = await takeAttempt(c.env.DB, [`password:${c.var.userId}`]);
  const row = await c.env.DB.prepare('SELECT password_hash FROM users WHERE id = ?').bind(c.var.userId).first<{ password_hash: string }>();
  if (!(await verifyKey(c.env.PEPPER, key, row!.password_hash))) {
    throw new ApiError(403, 'wrong_password');
  }
  await refund();
};
