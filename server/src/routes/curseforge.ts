import { Hono, type Context } from 'hono';
import { takeAttempt, WINDOW } from '../ratelimit';
import { requireAuth } from '../session';
import type { AppEnv } from '../types';
import { ApiError } from '../util';

const UPSTREAM = 'https://api.curseforge.com/v1';
const MINECRAFT = '432';
const CLASSES = ['6', '12', '6552'];
const PER_WINDOW = 300;
const PER_PAGE = 50;
const BATCH = 500;

const unavailable = (status: 502 | 503) => new ApiError(status, 'curseforge_unavailable');

const id = (c: Context<AppEnv>, name: string) => {
  const value = c.req.param(name) ?? '';
  if (!/^\d{1,10}$/.test(value)) throw new ApiError(400, 'invalid_request');
  return value;
};

const only = (c: Context<AppEnv>, names: string[]) => {
  const query = new URLSearchParams();
  for (const name of names) {
    const value = c.req.query(name);
    if (value !== undefined) query.set(name, value);
  }
  return query;
};

const requireClass = (query: URLSearchParams) => {
  if (!CLASSES.includes(query.get('classId') ?? '')) throw new ApiError(400, 'invalid_request');
};

const call = async (c: Context<AppEnv>, path: string, body?: unknown) => {
  const key = c.env.CURSEFORGE_KEY;
  if (!key) throw unavailable(503);
  await takeAttempt(c.env.DB, [`curseforge:${c.var.userId}`], PER_WINDOW, WINDOW);
  const response = await fetch(`${UPSTREAM}${path}`, {
    method: body === undefined ? 'GET' : 'POST',
    headers: { 'x-api-key': key, accept: 'application/json', ...(body === undefined ? {} : { 'content-type': 'application/json' }) },
    body: body === undefined ? undefined : JSON.stringify(body),
    cache: 'no-store',
  }).catch(() => {
    throw unavailable(502);
  });
  if (response.status === 401 || response.status === 403) throw unavailable(503);
  if (response.status === 404) throw new ApiError(404, 'not_found');
  if (response.status === 429) throw new ApiError(429, 'rate_limited');
  if (!response.ok) throw unavailable(502);
  return new Response(response.body, { headers: { 'content-type': 'application/json', 'cache-control': 'no-store' } });
};

const batch = async (c: Context<AppEnv>, field: string) => {
  const data = (await c.req.json().catch(() => null)) as Record<string, unknown> | null;
  const ids = data?.[field];
  const valid = Array.isArray(ids) && ids.length <= BATCH && ids.every((value) => Number.isSafeInteger(value) && value >= 0);
  if (!valid) throw new ApiError(400, 'invalid_request');
  return { [field]: ids };
};

export const curseforge = new Hono<AppEnv>();

curseforge.get('/search', requireAuth, (c) => {
  const query = only(c, ['classId', 'searchFilter', 'slug', 'gameVersion', 'gameVersions', 'modLoaderTypes', 'categoryIds', 'index', 'pageSize', 'sortField', 'sortOrder']);
  requireClass(query);
  if (Number(query.get('pageSize') ?? 0) > PER_PAGE) query.set('pageSize', String(PER_PAGE));
  query.set('gameId', MINECRAFT);
  return call(c, `/mods/search?${query}`);
});

curseforge.get('/categories', requireAuth, (c) => {
  const query = only(c, ['classId']);
  requireClass(query);
  query.set('gameId', MINECRAFT);
  return call(c, `/categories?${query}`);
});

curseforge.get('/mods/:id', requireAuth, (c) => call(c, `/mods/${id(c, 'id')}`));

curseforge.get('/mods/:id/description', requireAuth, (c) => call(c, `/mods/${id(c, 'id')}/description`));

curseforge.get('/mods/:id/files', requireAuth, (c) => {
  const path = `/mods/${id(c, 'id')}/files`;
  const query = only(c, ['gameVersion', 'modLoaderType', 'index', 'pageSize']).toString();
  return call(c, query ? `${path}?${query}` : path);
});

curseforge.get('/mods/:id/files/:file', requireAuth, (c) => call(c, `/mods/${id(c, 'id')}/files/${id(c, 'file')}`));

curseforge.get('/mods/:id/files/:file/changelog', requireAuth, (c) =>
  call(c, `/mods/${id(c, 'id')}/files/${id(c, 'file')}/changelog`),
);

curseforge.post('/mods', requireAuth, async (c) => call(c, '/mods', await batch(c, 'modIds')));

curseforge.post('/files', requireAuth, async (c) => call(c, '/mods/files', await batch(c, 'fileIds')));

curseforge.post('/fingerprints', requireAuth, async (c) =>
  call(c, `/fingerprints/${MINECRAFT}`, await batch(c, 'fingerprints')),
);
