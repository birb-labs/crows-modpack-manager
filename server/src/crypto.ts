import { b64url, fromB64url, timingSafeEqual } from './util';

const ITERATIONS = 100_000; // Workers rejects PBKDF2 above 100000 iterations
const enc = new TextEncoder();

const derive = async (pepper: string, password: string, salt: Uint8Array<ArrayBuffer>, iterations: number) => {
  const mac = await crypto.subtle.importKey('raw', enc.encode(pepper), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  const peppered = await crypto.subtle.sign('HMAC', mac, enc.encode(password));
  const key = await crypto.subtle.importKey('raw', peppered, 'PBKDF2', false, ['deriveBits']);
  return new Uint8Array(await crypto.subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', salt, iterations }, key, 256));
};

export const hashPassword = async (pepper: string, password: string) => {
  const salt = crypto.getRandomValues(new Uint8Array(16));
  const hash = await derive(pepper, password, salt, ITERATIONS);
  return `pbkdf2-p$${ITERATIONS}$${b64url(salt)}$${b64url(hash)}`;
};

export const verifyPassword = async (pepper: string, password: string, stored: string) => {
  const [scheme, iterations, salt, hash] = stored.split('$');
  if (scheme !== 'pbkdf2-p' || !iterations || !salt || !hash) return false;
  return timingSafeEqual(b64url(await derive(pepper, password, fromB64url(salt), Number(iterations))), hash);
};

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
    if (timingSafeEqual(await hotp(secret, step + drift), clean)) return true;
  }
  return false;
};

export const totpUri = (secret: string, account: string, issuer: string) =>
  `otpauth://totp/${encodeURIComponent(issuer)}:${encodeURIComponent(account)}?secret=${secret}&issuer=${encodeURIComponent(issuer)}`;

const CODE_CHARS = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';

export const newRecoveryCode = () => {
  const chars = Array.from(crypto.getRandomValues(new Uint8Array(10)), (b) => CODE_CHARS[b % CODE_CHARS.length]).join('');
  return `${chars.slice(0, 5)}-${chars.slice(5)}`;
};

export const normalizeRecovery = (code: string) => code.toUpperCase().replace(/[^A-Z0-9]/g, '');
