import { env, exports } from 'cloudflare:workers';
import { storeKey } from '../src/crypto';
import { now, randomToken, sha256, uid } from '../src/util';

export const KEY = 'k'.repeat(43);
export const SALT = 'AAECAwQFBgcICQoLDA0ODw';

interface Options {
  method?: string;
  token?: string;
  body?: unknown;
  headers?: Record<string, string>;
}

export const api = async (path: string, { method, token, body, headers = {} }: Options = {}) => {
  const raw = body instanceof Uint8Array;
  const response = await exports.default.fetch(`https://crows.birblabs.com${path}`, {
    method: method ?? (body === undefined ? 'GET' : 'POST'),
    headers: {
      ...(token ? { authorization: `Bearer ${token}` } : {}),
      ...(body === undefined ? {} : { 'content-type': raw ? 'image/png' : 'application/json' }),
      ...headers,
    },
    body: body === undefined ? undefined : raw ? body : JSON.stringify(body),
    redirect: 'manual',
  });
  const text = await response.text();
  const json = response.headers.get('content-type')?.includes('json');
  return { status: response.status, headers: response.headers, body: (json ? JSON.parse(text) : text) as any };
};

interface NewUser {
  username?: string;
  role?: string;
  key?: string | null;
  email?: string;
}

export const createUser = async (user: NewUser = {}) => {
  const id = uid();
  const { username = `user-${id.slice(0, 8)}`, role = 'member', key = KEY, email = `${username}@example.com` } = user;
  const hash = key === null ? null : await storeKey(env.PEPPER, SALT, key);
  await env.DB.prepare('INSERT INTO users (id, username, email, role, password_hash, created_at) VALUES (?, ?, ?, ?, ?, ?)')
    .bind(id, username, email, role, hash, now())
    .run();
  const token = randomToken();
  await env.DB.prepare('INSERT INTO sessions (id, user_id, device, created_at, last_used_at, expires_at) VALUES (?, ?, ?, ?, ?, ?)')
    .bind(await sha256(token), id, 'test', now(), now(), now() + 90 * 86_400_000)
    .run();
  return { id, username, email, token };
};
