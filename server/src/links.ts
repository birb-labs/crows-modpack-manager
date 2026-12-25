import { ApiError, now, randomToken, sha256 } from './util';

export type LinkKind = 'invite' | 'reset' | 'passkey';

const LIFETIME: Record<LinkKind, number> = {
  invite: 7 * 86_400_000,
  reset: 86_400_000,
  passkey: 10 * 60_000,
};

export const createLink = async (db: D1Database, userId: string, kind: LinkKind) => {
  const token = randomToken();
  await db.batch([
    db.prepare('DELETE FROM links WHERE (user_id = ? AND kind = ?) OR expires_at < ?').bind(userId, kind, now()),
    db.prepare('INSERT INTO links (id, user_id, kind, expires_at) VALUES (?, ?, ?, ?)')
      .bind(await sha256(token), userId, kind, now() + LIFETIME[kind]),
  ]);
  return token;
};

// Whoever changes the password expects links and half finished sign-ins to stop working
export const dropPending = (db: D1Database, userId: string) => [
  db.prepare('DELETE FROM links WHERE user_id = ?').bind(userId),
  db.prepare('DELETE FROM challenges WHERE user_id = ?').bind(userId),
];

export const findLink = async (db: D1Database, token: string, kinds: LinkKind[]) => {
  const id = await sha256(token);
  const row = await db.prepare('SELECT user_id, kind, expires_at FROM links WHERE id = ?')
    .bind(id)
    .first<{ user_id: string; kind: LinkKind; expires_at: number }>();
  if (!row || row.expires_at < now() || !kinds.includes(row.kind)) throw new ApiError(410, 'link_expired');
  return { id, userId: row.user_id };
};

export const consumeLink = async (db: D1Database, id: string) => {
  const row = await db.prepare('DELETE FROM links WHERE id = ? RETURNING user_id').bind(id).first();
  if (!row) throw new ApiError(410, 'link_expired');
};
