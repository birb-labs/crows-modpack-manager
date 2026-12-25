import { ApiError } from './util';

export const USERNAME = /^[a-z0-9_.-]{3,24}$/i;
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const KEY = /^[\w-]{43}$/;
const SALT = /^[\w-]{22}$/;

export const assertUsername = (value: string) => {
  if (!USERNAME.test(value)) throw new ApiError(400, 'invalid_username');
};

export const assertEmail = (value: string) => {
  if (value.length > 254 || !EMAIL.test(value)) throw new ApiError(400, 'invalid_email');
};

export const assertNewPassword = (key: string, salt: string) => {
  if (!KEY.test(key) || !SALT.test(salt)) throw new ApiError(400, 'invalid_password');
};

export const assertAvailable = async (db: D1Database, { username, email }: { username?: string; email?: string }, ownerId = '') => {
  for (const [column, value] of Object.entries({ username, email })) {
    if (value === undefined) continue;
    const taken = await db.prepare(`SELECT 1 FROM users WHERE ${column} = ? AND id <> ?`).bind(value, ownerId).first();
    if (taken) throw new ApiError(409, `${column}_taken`);
  }
};
