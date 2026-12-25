const MIN_ITERATIONS = 600_000;
const MAX_ITERATIONS = 2_000_000;

export const DEFAULT_ITERATIONS = MIN_ITERATIONS;

const toB64url = (bytes) => btoa(String.fromCharCode(...bytes)).replaceAll('+', '-').replaceAll('/', '_').replace(/=+$/, '');

const fromB64url = (text) => Uint8Array.from(atob(text.replaceAll('-', '+').replaceAll('_', '/')), (char) => char.charCodeAt(0));

export const newSalt = () => toB64url(crypto.getRandomValues(new Uint8Array(16)));

export async function deriveKey(password, salt, iterations) {
  if (!(iterations >= MIN_ITERATIONS && iterations <= MAX_ITERATIONS)) throw new Error('invalid_iterations');
  const material = await crypto.subtle.importKey('raw', new TextEncoder().encode(password.normalize('NFC')), 'PBKDF2', false, ['deriveBits']);
  const bits = await crypto.subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', salt: fromB64url(salt), iterations }, material, 256);
  return toB64url(new Uint8Array(bits));
}
