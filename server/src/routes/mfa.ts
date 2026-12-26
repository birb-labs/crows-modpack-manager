import { Hono } from 'hono';
import { issueCode } from '../codes';
import { newTotpSecret, totpUri, verifyTotp } from '../crypto';
import { consumeRecovery, issueRecoveryCodes, secondFactors, useTotp } from '../mfa';
import { takeAttempt } from '../ratelimit';
import { requireAuth, requirePassword } from '../session';
import { mfaRequired } from '../settings';
import type { AppEnv } from '../types';
import { loadUser } from '../users';
import { ApiError, now, readBody, sha256 } from '../util';

export const ISSUER = "Crow's Modpack Manager";

export const mfa = new Hono<AppEnv>();

mfa.post('/me/totp/setup', requireAuth, async (c) => {
  await requirePassword(c, (await readBody(c.req)).text('key'));
  const user = await loadUser(c.env.DB, c.var.userId);
  if (user.totp_enabled) throw new ApiError(409, 'totp_already_enabled');
  const secret = newTotpSecret();
  await c.env.DB.prepare('UPDATE users SET totp_secret = ? WHERE id = ?').bind(secret, user.id).run();
  return c.json({ secret, uri: totpUri(secret, user.username, ISSUER) });
});

mfa.post('/me/totp/enable', requireAuth, async (c) => {
  const code = (await readBody(c.req)).text('code');
  const user = await loadUser(c.env.DB, c.var.userId);
  if (user.totp_enabled) throw new ApiError(409, 'totp_already_enabled');
  if (!user.totp_secret || (await verifyTotp(user.totp_secret, code)) === null) throw new ApiError(400, 'invalid_code');
  await c.env.DB.prepare('UPDATE users SET totp_enabled = 1 WHERE id = ?').bind(user.id).run();
  return c.json({ recoveryCodes: await issueRecoveryCodes(c.env.DB, user.id) });
});

mfa.post('/me/totp/disable', requireAuth, async (c) => {
  await requirePassword(c, (await readBody(c.req)).text('key'));
  const id = c.var.userId;
  const factors = await secondFactors(c.env.DB, id);
  if (factors.totp && !factors.passkeys.length && (await mfaRequired(c.env.DB))) throw new ApiError(403, 'mfa_required');
  await c.env.DB.batch([
    c.env.DB.prepare('UPDATE users SET totp_secret = NULL, totp_enabled = 0 WHERE id = ?').bind(id),
    c.env.DB.prepare('DELETE FROM recovery_codes WHERE user_id = ?1 AND NOT EXISTS (SELECT 1 FROM passkeys WHERE user_id = ?1)').bind(id),
  ]);
  return c.body(null, 204);
});

mfa.post('/me/recovery', requireAuth, async (c) => {
  await requirePassword(c, (await readBody(c.req)).text('key'));
  const row = await c.env.DB.prepare(
    'SELECT totp_enabled + (SELECT COUNT(*) FROM passkeys WHERE user_id = ?1) AS n FROM users WHERE id = ?1',
  )
    .bind(c.var.userId)
    .first<{ n: number }>();
  if (!row!.n) throw new ApiError(409, 'mfa_disabled');
  return c.json({ recoveryCodes: await issueRecoveryCodes(c.env.DB, c.var.userId) });
});

export const webMfa = new Hono<AppEnv>().post('/mfa', async (c) => {
  const body = await readBody(c.req);
  const id = await sha256(body.text('ticket'));
  const ticket = await c.env.DB.prepare("SELECT user_id, data, expires_at FROM challenges WHERE id = ? AND kind = 'mfa'")
    .bind(id)
    .first<{ user_id: string; data: string; expires_at: number }>();
  if (!ticket || ticket.expires_at < now()) throw new ApiError(401, 'login_expired');
  const refund = await takeAttempt(c.env.DB, [`mfa:${ticket.user_id}`]);
  const user = await loadUser(c.env.DB, ticket.user_id);
  const recovery = body.text('recovery');
  const accepted = recovery
    ? await consumeRecovery(c.env.DB, user.id, recovery)
    : !!user.totp_enabled && (await useTotp(c.env.DB, user.id, user.totp_secret!, body.text('code')));
  if (!accepted || user.disabled) {
    throw new ApiError(401, 'invalid_code');
  }
  await refund();
  await c.env.DB.prepare('DELETE FROM challenges WHERE id = ?').bind(id).run();
  return c.json({ code: await issueCode(c.env.DB, user.id, ticket.data) });
});
