import { Hono } from 'hono';
import { requireAuth } from '../session';
import type { AppEnv } from '../types';
import { accountOf } from '../users';

export const me = new Hono<AppEnv>();

me.get('/me', requireAuth, async (c) => c.json(await accountOf(c.env.DB, c.var.userId)));

me.post('/logout', requireAuth, async (c) => {
  await c.env.DB.prepare('DELETE FROM sessions WHERE id = ?').bind(c.var.sessionId).run();
  return c.body(null, 204);
});
