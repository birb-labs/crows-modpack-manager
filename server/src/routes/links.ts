import { Hono } from 'hono';
import { storeKey } from '../crypto';
import { consumeLink, dropPending, findLink } from '../links';
import { MINUTE, takeAttempt } from '../ratelimit';
import { registrationOpen } from '../settings';
import type { AppEnv } from '../types';
import { assertAvailable, assertEmail, assertNewPassword, assertUsername } from '../validate';
import { ApiError, clientIp, now, readBody, uid } from '../util';

export const webLinks = new Hono<AppEnv>();

webLinks.post('/link', async (c) => {
  const body = await readBody(c.req);
  const refund = await takeAttempt(c.env.DB, [`link:${clientIp(c.req.raw)}`], 20);
  const link = await findLink(c.env.DB, body.text('token'), ['invite', 'reset']);
  await refund();
  const key = body.text('key');
  const salt = body.text('salt');
  assertNewPassword(key, salt);
  await consumeLink(c.env.DB, link.id);
  await c.env.DB.batch([
    c.env.DB.prepare('UPDATE users SET password_hash = ?, password_changed_at = ? WHERE id = ?')
      .bind(await storeKey(c.env.PEPPER, salt, key), now(), link.userId),
    c.env.DB.prepare('DELETE FROM sessions WHERE user_id = ?').bind(link.userId),
    c.env.DB.prepare('DELETE FROM auth_codes WHERE user_id = ?').bind(link.userId),
    ...dropPending(c.env.DB, link.userId),
  ]);
  return c.body(null, 204);
});

webLinks.post('/register', async (c) => {
  if (!(await registrationOpen(c.env.DB))) throw new ApiError(403, 'registration_closed');
  const body = await readBody(c.req);
  const username = body.text('username').trim();
  const email = body.text('email').trim();
  const key = body.text('key');
  const salt = body.text('salt');
  assertUsername(username);
  assertEmail(email);
  assertNewPassword(key, salt);
  const ip = clientIp(c.req.raw);
  await takeAttempt(c.env.DB, [`register-try:${ip}`], 15, 60 * MINUTE);
  const refund = await takeAttempt(c.env.DB, [`register:${ip}`], 5, 60 * MINUTE);
  try {
    await assertAvailable(c.env.DB, { username, email });
    await c.env.DB.prepare(
      "INSERT INTO users (id, username, email, role, password_hash, password_changed_at, created_at) VALUES (?, ?, ?, 'member', ?, ?, ?)",
    )
      .bind(uid(), username, email, await storeKey(c.env.PEPPER, salt, key), now(), now())
      .run();
  } catch (error) {
    await refund();
    throw error;
  }
  return c.json({ ok: true }, 201);
});
