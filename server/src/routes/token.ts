import { Hono } from 'hono';
import { startSession } from '../session';
import type { AppEnv } from '../types';
import { accountOf, loadUser } from '../users';
import { ApiError, now, readBody, sha256 } from '../util';

export const token = new Hono<AppEnv>().post('/token', async (c) => {
  const body = await readBody(c.req);
  const row = await c.env.DB.prepare('DELETE FROM auth_codes WHERE id = ? RETURNING user_id, code_challenge, expires_at')
    .bind(await sha256(body.text('code')))
    .first<{ user_id: string; code_challenge: string; expires_at: number }>();
  if (!row || row.expires_at < now() || (await sha256(body.text('verifier'))) !== row.code_challenge) {
    throw new ApiError(401, 'invalid_code');
  }
  if ((await loadUser(c.env.DB, row.user_id)).disabled) throw new ApiError(401, 'invalid_code');
  const account = await accountOf(c.env.DB, row.user_id);
  return c.json({ token: await startSession(c.env.DB, row.user_id, body.text('device')), account });
});
