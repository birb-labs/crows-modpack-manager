import { env } from 'cloudflare:workers';
import { afterEach, describe, expect, it, vi } from 'vitest';
import app from '../src/index';
import { api, createUser } from './helpers';

const upstream = (reply: () => Response = () => Response.json({ data: [] })) => {
  const calls: { url: string; method: string; headers: Headers; text: string }[] = [];
  vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
    const request = new Request(input as RequestInfo, init);
    calls.push({ url: request.url, method: request.method, headers: request.headers, text: await request.text() });
    return reply();
  });
  return calls;
};

const signedIn = async () => (await createUser({ username: `u${crypto.randomUUID().slice(0, 8)}` })).token;

afterEach(() => {
  vi.restoreAllMocks();
});

describe('CurseForge relay', () => {
  it('needs a session', async () => {
    const calls = upstream();
    expect((await api('/api/curseforge/search?classId=6')).status).toBe(401);
    expect(calls).toHaveLength(0);
  });

  it('searches Minecraft only, with the key', async () => {
    const calls = upstream(() => Response.json({ data: [{ id: 1 }] }, { headers: { 'x-upstream': 'secret' } }));
    const token = await signedIn();
    const result = await api('/api/curseforge/search?classId=6&searchFilter=jei&gameId=1&evil=1', { token });

    expect(result.status).toBe(200);
    expect(result.body).toEqual({ data: [{ id: 1 }] });
    const sent = new URL(calls[0]!.url);
    expect(sent.origin + sent.pathname).toBe('https://api.curseforge.com/v1/mods/search');
    expect(sent.searchParams.get('gameId')).toBe('432');
    expect(sent.searchParams.get('searchFilter')).toBe('jei');
    expect(sent.searchParams.get('classId')).toBe('6');
    expect(sent.searchParams.has('evil')).toBe(false);
    expect(calls[0]!.headers.get('x-api-key')).toBe('test-key');
    expect(calls[0]!.headers.has('authorization')).toBe(false);
    expect(result.headers.get('cache-control')).toBe('no-store');
    expect(result.headers.has('x-upstream')).toBe(false);
    expect(JSON.stringify([result.body, [...result.headers]])).not.toContain('test-key');
  });

  it('keeps the page size within what CurseForge takes', async () => {
    const calls = upstream();
    await api('/api/curseforge/search?classId=6&pageSize=1000', { token: await signedIn() });
    expect(new URL(calls[0]!.url).searchParams.get('pageSize')).toBe('50');
  });

  it('refuses other classes, bad ids and unknown routes', async () => {
    const calls = upstream();
    const token = await signedIn();
    for (const [path, status] of [
      ['/search?classId=4471', 400],
      ['/search', 400],
      ['/mods/abc', 400],
      ['/mods/1/files/x', 400],
      ['/mods/1/files/2/download-url', 404],
      ['/games', 404],
    ] as const) {
      expect((await api(`/api/curseforge${path}`, { token })).status, path).toBe(status);
    }
    expect(calls).toHaveLength(0);
  });

  it('forwards the pages of one mod', async () => {
    const calls = upstream();
    const token = await signedIn();
    for (const path of ['/mods/12', '/mods/12/description', '/mods/12/files?gameVersion=1.20.1&index=50', '/mods/12/files/34', '/mods/12/files/34/changelog']) {
      expect((await api(`/api/curseforge${path}`, { token })).status, path).toBe(200);
    }
    expect(calls.map((call) => call.url.replace('https://api.curseforge.com/v1', ''))).toEqual([
      '/mods/12',
      '/mods/12/description',
      '/mods/12/files?gameVersion=1.20.1&index=50',
      '/mods/12/files/34',
      '/mods/12/files/34/changelog',
    ]);
  });

  it('passes the search filters on and lists the categories of a class', async () => {
    const calls = upstream();
    const token = await signedIn();
    await api('/api/curseforge/search?classId=6&categoryIds=%5B412%5D&gameVersions=%5B%221.20.1%22%5D', { token });
    const searched = new URL(calls[0]!.url);
    expect(searched.searchParams.get('categoryIds')).toBe('[412]');
    expect(searched.searchParams.get('gameVersions')).toBe('["1.20.1"]');

    expect((await api('/api/curseforge/categories?classId=12&gameId=1', { token })).status).toBe(200);
    expect(calls[1]!.url).toBe('https://api.curseforge.com/v1/categories?classId=12&gameId=432');
    expect((await api('/api/curseforge/categories?classId=4471', { token })).status).toBe(400);
    expect((await api('/api/curseforge/categories?classId=6')).status).toBe(401);
  });

  it('forwards batches of ids', async () => {
    const calls = upstream();
    const token = await signedIn();
    for (const [path, body, target] of [
      ['/mods', { modIds: [1, 2], extra: true }, '/v1/mods'],
      ['/files', { fileIds: [3] }, '/v1/mods/files'],
      ['/fingerprints', { fingerprints: [4294967295] }, '/v1/fingerprints/432'],
    ] as const) {
      expect((await api(`/api/curseforge${path}`, { token, body })).status, path).toBe(200);
      const sent = calls.at(-1)!;
      expect([sent.method, new URL(sent.url).pathname]).toEqual(['POST', target]);
      expect(sent.headers.get('content-type')).toBe('application/json');
      const { extra: _, ...wanted } = body as Record<string, unknown>;
      expect(JSON.parse(sent.text)).toEqual(wanted);
    }
    for (const body of [{ fileIds: Array.from({ length: 501 }, (_, i) => i) }, { fileIds: ['1'] }, { fileIds: [1.5] }, {}]) {
      expect((await api('/api/curseforge/files', { token, body })).status).toBe(400);
    }
    expect(calls).toHaveLength(3);
  });

  it('hides what went wrong upstream', async () => {
    const token = await signedIn();
    for (const [from, status, error] of [
      [403, 503, 'curseforge_unavailable'],
      [401, 503, 'curseforge_unavailable'],
      [404, 404, 'not_found'],
      [429, 429, 'rate_limited'],
      [500, 502, 'curseforge_unavailable'],
    ] as const) {
      upstream(() => new Response('the key is test-key', { status: from }));
      const result = await api('/api/curseforge/mods/1', { token });
      expect([result.status, result.body], String(from)).toEqual([status, { error }]);
      vi.restoreAllMocks();
    }
    vi.spyOn(globalThis, 'fetch').mockRejectedValue(new TypeError('network'));
    expect((await api('/api/curseforge/mods/1', { token })).status).toBe(502);
  });

  it('limits each account', async () => {
    upstream();
    const token = await signedIn();
    for (let i = 0; i < 300; i++) {
      expect((await api('/api/curseforge/mods/1', { token })).status).toBe(200);
    }
    const refused = await api('/api/curseforge/mods/1', { token });
    expect([refused.status, refused.body]).toEqual([429, { error: 'rate_limited' }]);
    expect((await api('/api/curseforge/mods/1', { token: await signedIn() })).status).toBe(200);
  }, 30_000);

  it('is off without a key', async () => {
    const calls = upstream();
    const token = await signedIn();
    const response = await app.request(
      '/api/curseforge/mods/1',
      { headers: { authorization: `Bearer ${token}` } },
      { ...env, CURSEFORGE_KEY: undefined },
    );
    expect([response.status, await response.json()]).toEqual([503, { error: 'curseforge_unavailable' }]);
    const info = await app.request('/api/info', {}, { ...env, CURSEFORGE_KEY: undefined });
    expect(await info.json()).toMatchObject({ curseforge: false });
    expect(calls).toHaveLength(0);
  });
});
