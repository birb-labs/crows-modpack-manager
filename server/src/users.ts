import { ITERATIONS, kdfOf } from './crypto';
import { mfaRequired } from './settings';
import type { Role } from './types';
import { ApiError } from './util';

export interface UserRow {
  id: string;
  username: string;
  email: string;
  role: Role;
  password_hash: string | null;
  password_changed_at: number;
  totp_secret: string | null;
  totp_enabled: number;
  disabled: number;
  avatar_version: string | null;
  bio: string;
  gender: string;
  pronouns: string;
  phone: string;
  first_name: string;
  middle_name: string;
  last_name: string;
  country: string;
  state: string;
  visibility: string;
  created_at: number;
  last_login_at: number | null;
}

export const USER_COLUMNS =
  'id, username, email, role, password_hash, password_changed_at, totp_secret, totp_enabled, disabled, avatar_version, ' +
  'bio, gender, pronouns, phone, first_name, middle_name, last_name, country, state, visibility, created_at, last_login_at';

export const TEXT_FIELDS = {
  bio: 'bio',
  gender: 'gender',
  pronouns: 'pronouns',
  phone: 'phone',
  firstName: 'first_name',
  middleName: 'middle_name',
  lastName: 'last_name',
  country: 'country',
  state: 'state',
} as const;

export type Visibility = 'all' | 'friends' | 'me';

export const DEFAULT_VISIBILITY: Record<string, Visibility> = {
  avatar: 'all',
  bio: 'all',
  gender: 'me',
  pronouns: 'all',
  phone: 'me',
  firstName: 'me',
  middleName: 'me',
  lastName: 'me',
  country: 'all',
  state: 'all',
};

export const visibilityOf = (user: UserRow): Record<string, Visibility> => ({ ...DEFAULT_VISIBILITY, ...JSON.parse(user.visibility) });

export const profileOf = (user: UserRow) =>
  Object.fromEntries(Object.entries(TEXT_FIELDS).map(([field, column]) => [field, user[column]])) as Record<string, string>;

export const loadUser = async (db: D1Database, id: string) => {
  const row = await db.prepare(`SELECT ${USER_COLUMNS} FROM users WHERE id = ?`).bind(id).first<UserRow>();
  if (!row) throw new ApiError(404, 'not_found');
  return row;
};

export const findByIdentifier = (db: D1Database, identifier: string) =>
  db.prepare(`SELECT ${USER_COLUMNS} FROM users WHERE username = ?1 OR email = ?1`).bind(identifier).first<UserRow>();

export const accountOf = async (db: D1Database, id: string) => {
  const user = await loadUser(db, id);
  const [passkeys, codes, pending] = await db.batch<Record<string, unknown>>([
    db.prepare('SELECT id, name, created_at AS createdAt, last_used_at AS lastUsedAt FROM passkeys WHERE user_id = ? ORDER BY created_at').bind(id),
    db.prepare('SELECT COUNT(*) AS n FROM recovery_codes WHERE user_id = ? AND used_at IS NULL').bind(id),
    db.prepare(
      "SELECT COUNT(*) AS n FROM friendships f JOIN users u ON u.id = f.requester_id WHERE f.addressee_id = ? AND f.status = 'pending' AND u.disabled = 0",
    ).bind(id),
  ]);
  return {
    mfaRequired: await mfaRequired(db),
    id: user.id,
    username: user.username,
    email: user.email,
    role: user.role,
    totp: !!user.totp_enabled,
    recoveryCodesLeft: codes!.results[0]!.n as number,
    passwordChangedAt: user.password_changed_at,
    passkeys: passkeys!.results,
    profile: profileOf(user),
    visibility: visibilityOf(user),
    pendingRequests: pending!.results[0]!.n as number,
    avatarVersion: user.avatar_version,
    kdf: user.password_hash ? kdfOf(user.password_hash) : { salt: '', iterations: ITERATIONS },
  };
};
