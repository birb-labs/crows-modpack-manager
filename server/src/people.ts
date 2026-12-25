import type { Role } from './types';
import { loadUser, USER_COLUMNS, visibilityOf, type UserRow, type Visibility } from './users';
import { ApiError } from './util';

export type Relationship = 'self' | 'friend' | 'stranger';

export const canSee = (level: Visibility, relationship: Relationship) =>
  relationship === 'self' || level === 'all' || (level === 'friends' && relationship === 'friend');

export const personOf = (user: UserRow, relationship: Relationship) => ({
  id: user.id,
  username: user.username,
  role: user.role as Role,
  avatarVersion: canSee(visibilityOf(user).avatar!, relationship) ? user.avatar_version : null,
});

export const relationshipBetween = async (db: D1Database, viewer: string, id: string): Promise<Relationship> => {
  if (viewer === id) return 'self';
  const row = await db.prepare(
    "SELECT 1 FROM friendships WHERE status = 'accepted' AND ((requester_id = ?1 AND addressee_id = ?2) OR (requester_id = ?2 AND addressee_id = ?1))",
  )
    .bind(viewer, id)
    .first();
  return row ? 'friend' : 'stranger';
};

export const visibleUser = async (db: D1Database, viewer: string, id: string) => {
  const user = await loadUser(db, id);
  if (user.disabled && user.id !== viewer) throw new ApiError(404, 'not_found');
  return { user, relationship: await relationshipBetween(db, viewer, id) };
};

export const peopleWhere = async (db: D1Database, condition: string, ...values: string[]) =>
  (await db.prepare(`SELECT ${USER_COLUMNS} FROM users WHERE disabled = 0 AND ${condition} ORDER BY username`).bind(...values).all<UserRow>())
    .results;
