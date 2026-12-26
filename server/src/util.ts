export class ApiError extends Error {
  constructor(
    public status: 400 | 401 | 403 | 404 | 409 | 410 | 429 | 502 | 503,
    public code: string,
  ) {
    super(code);
  }
}

export const now = () => Date.now();
export const uid = () => crypto.randomUUID();

const enc = new TextEncoder();

export const b64url = (bytes: ArrayBuffer | Uint8Array) => {
  const u = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  let s = '';
  for (const b of u) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
};

export const fromB64url = (s: string) => {
  const padded = s.replace(/-/g, '+').replace(/_/g, '/') + '==='.slice((s.length + 3) % 4);
  const bin = atob(padded);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
};

export const randomToken = (bytes = 32) => b64url(crypto.getRandomValues(new Uint8Array(bytes)));

export const sha256 = async (text: string) => b64url(await crypto.subtle.digest('SHA-256', enc.encode(text)));

export const timingSafeEqual = (a: string, b: string) => {
  const x = enc.encode(a);
  const y = enc.encode(b);
  let diff = x.length ^ y.length;
  for (let i = 0; i < Math.max(x.length, y.length); i++) diff |= (x[i] ?? 0) ^ (y[i] ?? 0);
  return diff === 0;
};

export const clientIp = (request: Request) => request.headers.get('cf-connecting-ip') ?? 'local';

export const readBody = async (request: { json: () => Promise<unknown> }) => {
  const data = (await request.json().catch(() => null)) as Record<string, unknown> | null;
  return {
    raw: data ?? {},
    text: (name: string) => (typeof data?.[name] === 'string' ? (data[name] as string) : ''),
  };
};
