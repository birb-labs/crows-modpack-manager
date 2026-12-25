import { b64url, timingSafeEqual } from './util';

export const ITERATIONS = 600_000;
const enc = new TextEncoder();

const hmac = async (secret: string, text: string) => {
  const key = await crypto.subtle.importKey('raw', enc.encode(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  return new Uint8Array(await crypto.subtle.sign('HMAC', key, enc.encode(text)));
};

// The client runs PBKDF2: the server cannot afford it within the free plan CPU limit.
export const storeKey = async (pepper: string, salt: string, key: string) =>
  `client$${ITERATIONS}$${salt}$${b64url(await hmac(pepper, key))}`;

export const verifyKey = async (pepper: string, key: string, stored: string) => {
  const [scheme, , salt, mac] = stored.split('$');
  if (scheme !== 'client' || !salt || !mac) return false;
  return timingSafeEqual(b64url(await hmac(pepper, key)), mac);
};

export const kdfOf = (stored: string) => {
  const [, iterations, salt] = stored.split('$');
  return { salt: salt!, iterations: Number(iterations) };
};

export const fakeSalt = async (pepper: string, identifier: string) =>
  b64url((await hmac(pepper, `salt:${identifier.toLowerCase()}`)).slice(0, 16));

const ALPHABET = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';

const base32Encode = (bytes: Uint8Array) => {
  let bits = 0;
  let value = 0;
  let out = '';
  for (const b of bytes) {
    value = (value << 8) | b;
    bits += 8;
    while (bits >= 5) {
      out += ALPHABET[(value >>> (bits - 5)) & 31];
      bits -= 5;
    }
  }
  if (bits > 0) out += ALPHABET[(value << (5 - bits)) & 31];
  return out;
};

const base32Decode = (text: string) => {
  let bits = 0;
  let value = 0;
  const out: number[] = [];
  for (const ch of text) {
    value = ((value << 5) | ALPHABET.indexOf(ch)) & 0xfff;
    bits += 5;
    if (bits >= 8) {
      out.push((value >>> (bits - 8)) & 255);
      bits -= 8;
    }
  }
  return new Uint8Array(out);
};

export const newTotpSecret = () => base32Encode(crypto.getRandomValues(new Uint8Array(20)));

export const hotp = async (secret: string, counter: number) => {
  const key = await crypto.subtle.importKey('raw', base32Decode(secret), { name: 'HMAC', hash: 'SHA-1' }, false, ['sign']);
  const message = new DataView(new ArrayBuffer(8));
  message.setUint32(0, Math.floor(counter / 2 ** 32));
  message.setUint32(4, counter >>> 0);
  const mac = new Uint8Array(await crypto.subtle.sign('HMAC', key, message.buffer));
  const offset = mac[mac.length - 1]! & 15;
  const binary = ((mac[offset]! & 127) << 24) | (mac[offset + 1]! << 16) | (mac[offset + 2]! << 8) | mac[offset + 3]!;
  return String(binary % 1_000_000).padStart(6, '0');
};

export const verifyTotp = async (secret: string, code: string, at = Date.now()) => {
  const clean = code.replace(/\s+/g, '');
  const step = Math.floor(at / 30_000);
  for (let drift = -1; drift <= 1; drift++) {
    if (timingSafeEqual(await hotp(secret, step + drift), clean)) return step + drift;
  }
  return null;
};

export const totpUri = (secret: string, account: string, issuer: string) =>
  `otpauth://totp/${encodeURIComponent(issuer)}:${encodeURIComponent(account)}?secret=${secret}&issuer=${encodeURIComponent(issuer)}`;

const CODE_CHARS = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';

export const newRecoveryCode = () => {
  const chars = Array.from(crypto.getRandomValues(new Uint8Array(10)), (b) => CODE_CHARS[b % CODE_CHARS.length]).join('');
  return `${chars.slice(0, 5)}-${chars.slice(5)}`;
};

export const normalizeRecovery = (code: string) => code.toUpperCase().replace(/[^A-Z0-9]/g, '');
