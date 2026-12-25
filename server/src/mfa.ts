import { newRecoveryCode, normalizeRecovery } from './crypto';
import { now, sha256 } from './util';

export const issueRecoveryCodes = async (db: D1Database, userId: string) => {
  const codes = Array.from({ length: 10 }, newRecoveryCode);
  const hashes = await Promise.all(codes.map((code) => sha256(normalizeRecovery(code))));
  await db.batch([
    db.prepare('DELETE FROM recovery_codes WHERE user_id = ?').bind(userId),
    ...hashes.map((hash) => db.prepare('INSERT INTO recovery_codes (user_id, code_hash) VALUES (?, ?)').bind(userId, hash)),
  ]);
  return codes;
};

export const consumeRecovery = async (db: D1Database, userId: string, code: string) => {
  const used = await db.prepare(
    'UPDATE recovery_codes SET used_at = ? WHERE user_id = ? AND code_hash = ? AND used_at IS NULL RETURNING id',
  )
    .bind(now(), userId, await sha256(normalizeRecovery(code)))
    .first();
  return !!used;
};

export const clearMfa = (db: D1Database, userId: string) =>
  db.batch([
    db.prepare('UPDATE users SET totp_secret = NULL, totp_enabled = 0 WHERE id = ?').bind(userId),
    db.prepare('DELETE FROM passkeys WHERE user_id = ?').bind(userId),
    db.prepare('DELETE FROM recovery_codes WHERE user_id = ?').bind(userId),
    db.prepare("DELETE FROM links WHERE user_id = ? AND kind = 'passkey'").bind(userId),
    db.prepare('DELETE FROM challenges WHERE user_id = ?').bind(userId),
  ]);
