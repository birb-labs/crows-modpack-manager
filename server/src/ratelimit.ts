import { ApiError, now } from './util';

export const MINUTE = 60_000;
export const WINDOW = 15 * MINUTE;
const LONGEST_WINDOW = 60 * MINUTE;

// Counts and records in one statement, so parallel requests cannot all pass the same count.
// The returned function gives the attempt back, for the calls that only count failures.
export const takeAttempt = async (db: D1Database, keys: string[], max = 8, window = WINDOW) => {
  const [, ...taken] = await db.batch<{ id: number }>([
    db.prepare('DELETE FROM login_attempts WHERE at < ?').bind(now() - LONGEST_WINDOW),
    ...keys.map((key) =>
      db.prepare(
        'INSERT INTO login_attempts (key, at) SELECT ?1, ?2 WHERE (SELECT COUNT(*) FROM login_attempts WHERE key = ?1 AND at > ?3) < ?4 RETURNING rowid AS id',
      ).bind(key, now(), now() - window, max),
    ),
  ]);
  const ids = taken.flatMap((result) => result.results.map((row) => row.id));
  const refund = async () => {
    if (ids.length) await db.batch(ids.map((id) => db.prepare('DELETE FROM login_attempts WHERE rowid = ?').bind(id)));
  };
  if (ids.length < keys.length) {
    await refund();
    throw new ApiError(429, 'rate_limited');
  }
  return refund;
};
