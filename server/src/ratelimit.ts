import { ApiError, now } from './util';

export const MINUTE = 60_000;
export const WINDOW = 15 * MINUTE;
const LONGEST_WINDOW = 60 * MINUTE;

export const checkRate = async (db: D1Database, keys: string[], max = 8, window = WINDOW) => {
  for (const key of keys) {
    const row = await db.prepare('SELECT COUNT(*) AS n FROM login_attempts WHERE key = ? AND at > ?')
      .bind(key, now() - window)
      .first<{ n: number }>();
    if (row!.n >= max) throw new ApiError(429, 'rate_limited');
  }
};

export const recordAttempt = async (db: D1Database, keys: string[]) => {
  await db.batch([
    ...keys.map((key) => db.prepare('INSERT INTO login_attempts (key, at) VALUES (?, ?)').bind(key, now())),
    db.prepare('DELETE FROM login_attempts WHERE at < ?').bind(now() - LONGEST_WINDOW),
  ]);
};
