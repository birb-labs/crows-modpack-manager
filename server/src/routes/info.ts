import { Hono } from 'hono';
import { registrationOpen } from '../settings';
import type { AppEnv } from '../types';

export const info = new Hono<AppEnv>().get('/info', async (c) =>
  c.json({ name: c.env.SERVER_NAME, api: 1, registrationOpen: await registrationOpen(c.env.DB), curseforge: !!c.env.CURSEFORGE_KEY }),
);
