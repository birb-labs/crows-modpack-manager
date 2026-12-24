import { Hono } from 'hono';
import { issueCode, PKCE_CHALLENGE } from '../codes';
import { fakeSalt, ITERATIONS, kdfOf, storeKey, verifyKey } from '../crypto';
import { checkRate, recordAttempt } from '../ratelimit';
import type { AppEnv } from '../types';
import { findByIdentifier } from '../users';
import { ApiError, clientIp, now, randomToken, readBody, sha256 } from '../util';

export const webLogin = new Hono<AppEnv>();

webLogin.post('/prelogin', async (c) => {
  const identifier = (await readBody(c.req)).text('identifier').trim();
  const user = await findByIdentifier(c.env.DB, identifier);
  if (user?.password_hash) return c.json(kdfOf(user.password_hash));
  return c.json({ salt: await fakeSalt(c.env.PEPPER, identifier), iterations: ITERATIONS });
});

webLogin.post('/login', async (c) => {
  const body = await readBody(c.req);
  const identifier = body.text('identifier').trim().toLowerCase();
  const challenge = body.text('challenge');
  if (!PKCE_CHALLENGE.test(challenge)) throw new ApiError(400, 'invalid_challenge');
  const user = await findByIdentifier(c.env.DB, identifier);
  const attempts = [`ip:${clientIp(c.req.raw)}`, `user:${user?.id ?? identifier}`];
  await checkRate(c.env.DB, attempts);
  const stored = user?.password_hash ?? (await storeKey(c.env.PEPPER, '-', randomToken()));
  const matches = await verifyKey(c.env.PEPPER, body.text('key'), stored);
  if (!user?.password_hash || !matches || user.disabled) {
    await recordAttempt(c.env.DB, attempts);
    throw new ApiError(401, 'invalid_credentials');
  }
  const passkeys = await c.env.DB.prepare('SELECT COUNT(*) AS n FROM passkeys WHERE user_id = ?').bind(user.id).first<{ n: number }>();
  if (user.totp_enabled || passkeys!.n > 0) {
    const ticket = randomToken(24);
    await c.env.DB.prepare("INSERT INTO challenges (id, kind, user_id, data, expires_at) VALUES (?, 'mfa', ?, ?, ?)")
      .bind(await sha256(ticket), user.id, challenge, now() + 5 * 60_000)
      .run();
    return c.json({ mfa: { ticket, totp: !!user.totp_enabled, passkey: passkeys!.n > 0 } });
  }
  return c.json({ code: await issueCode(c.env.DB, user.id, challenge) });
});
