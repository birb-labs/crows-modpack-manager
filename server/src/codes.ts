import { now, randomToken, sha256 } from './util';

export const PKCE_CHALLENGE = /^[\w-]{43}$/;

export const issueCode = async (db: D1Database, userId: string, codeChallenge: string) => {
  const code = randomToken();
  await db.batch([
    db.prepare('INSERT INTO auth_codes (id, user_id, code_challenge, expires_at) VALUES (?, ?, ?, ?)')
      .bind(await sha256(code), userId, codeChallenge, now() + 60_000),
    db.prepare('DELETE FROM auth_codes WHERE expires_at < ?').bind(now() - 60_000),
  ]);
  return code;
};
