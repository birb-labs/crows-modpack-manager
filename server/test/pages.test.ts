import { describe, expect, it } from 'vitest';
import { setRegistration } from '../src/settings';
import { env } from 'cloudflare:workers';
import { api, pkce } from './helpers';

const query = async (changes: Record<string, string> = {}) =>
  new URLSearchParams({ challenge: await pkce(), state: 'abc-123', port: '50123', ...changes }).toString();

const page = async (path: string, language = 'en-US') => api(path, { headers: { 'accept-language': language } });

describe('browser pages', () => {
  it('serves each page in the requested language', async () => {
    const paths = [`/authorize?${await query()}`, '/invite', '/reset', '/passkey'];
    for (const path of paths) {
      const response = await page(path);
      expect(response.status, path).toBe(200);
      expect(response.headers.get('content-type')).toContain('text/html');
      expect(response.body).toContain('<html lang="en-US">');
    }
    const spanish = await page(`/authorize?${await query({ lang: 'es' })}`, 'pt-BR');
    expect(spanish.body).toContain('<h1>Iniciar sesi\u00f3n</h1>');
    expect((await page('/reset', 'fr-FR, pt;q=0.8, en;q=0.5')).body).toContain('<html lang="pt-BR">');
    expect((await page('/reset', 'fr-FR')).body).toContain('<html lang="en-US">');
  });

  it('allows only its own scripts and no framing', async () => {
    const response = await page('/invite');
    const policy = response.headers.get('content-security-policy')!;
    expect(policy).toContain("default-src 'self'");
    expect(policy).toContain("frame-ancestors 'none'");
    expect(response.headers.get('referrer-policy')).toBe('no-referrer');
    expect(response.headers.get('cache-control')).toBe('no-store');
    expect(response.body).not.toMatch(/<script(?![^>]*\bsrc=)/);
    expect(response.body).not.toMatch(/\son\w+=/);
  });

  it('never submits a form as a GET', async () => {
    await setRegistration(env.DB, true);
    for (const path of [`/authorize?${await query()}`, `/register?${await query()}`, '/invite', '/reset', '/passkey']) {
      const forms = (await page(path)).body.match(/<form[^>]*>/g) as string[];
      expect(forms.length, path).toBeGreaterThan(0);
      for (const form of forms) expect(form).toContain('method="post"');
    }
  });

  it('refuses a sign in without a valid loopback callback', async () => {
    const broken: Record<string, string>[] = [{ port: '80' }, { port: 'abc' }, { port: '70000' }, { challenge: 'short' }, { state: '' }, { state: '<b>' }];
    for (const changes of broken) {
      for (const path of ['/authorize', '/register']) {
        const response = await page(`${path}?${await query(changes)}`);
        expect(response.status, JSON.stringify(changes)).toBe(400);
        expect(response.body).not.toContain('<form');
      }
    }
  });

  it('offers registration only when the server is open to it', async () => {
    await setRegistration(env.DB, false);
    const authorize = `/authorize?${await query()}`;
    expect((await page(authorize)).body).not.toContain('/register?');
    expect((await page(`/register?${await query()}`)).status).toBe(403);
    await setRegistration(env.DB, true);
    const open = await page(authorize);
    expect(open.body).toContain(`href="/register?challenge=${await pkce()}&amp;state=abc-123&amp;port=50123&amp;lang=en-US"`);
    expect((await page(`/register?${await query()}`)).status).toBe(200);
  });
});
