CREATE TABLE users (
  id TEXT PRIMARY KEY,
  username TEXT NOT NULL UNIQUE COLLATE NOCASE,
  email TEXT NOT NULL UNIQUE COLLATE NOCASE,
  role TEXT NOT NULL CHECK (role IN ('root','admin','editor','member')),
  password_hash TEXT,
  password_changed_at INTEGER NOT NULL DEFAULT 0,
  totp_secret TEXT,
  totp_enabled INTEGER NOT NULL DEFAULT 0,
  disabled INTEGER NOT NULL DEFAULT 0,
  avatar BLOB,
  avatar_version TEXT,
  bio TEXT NOT NULL DEFAULT '',
  gender TEXT NOT NULL DEFAULT '',
  pronouns TEXT NOT NULL DEFAULT '',
  phone TEXT NOT NULL DEFAULT '',
  first_name TEXT NOT NULL DEFAULT '',
  middle_name TEXT NOT NULL DEFAULT '',
  last_name TEXT NOT NULL DEFAULT '',
  country TEXT NOT NULL DEFAULT '',
  state TEXT NOT NULL DEFAULT '',
  visibility TEXT NOT NULL DEFAULT '{}',
  created_at INTEGER NOT NULL,
  last_login_at INTEGER
);

CREATE TRIGGER users_root_no_delete BEFORE DELETE ON users WHEN OLD.role = 'root'
BEGIN SELECT RAISE(ABORT, 'root user cannot be deleted'); END;

CREATE TRIGGER users_root_no_demote BEFORE UPDATE OF role ON users WHEN OLD.role = 'root' AND NEW.role <> 'root'
BEGIN SELECT RAISE(ABORT, 'root user cannot change role'); END;

CREATE TRIGGER users_root_no_disable BEFORE UPDATE OF disabled ON users WHEN OLD.role = 'root' AND NEW.disabled = 1
BEGIN SELECT RAISE(ABORT, 'root user cannot be disabled'); END;

CREATE TRIGGER users_single_root_insert BEFORE INSERT ON users
WHEN NEW.role = 'root' AND EXISTS (SELECT 1 FROM users WHERE role = 'root')
BEGIN SELECT RAISE(ABORT, 'there can be only one root user'); END;

CREATE TRIGGER users_single_root_update BEFORE UPDATE OF role ON users
WHEN NEW.role = 'root' AND OLD.role <> 'root' AND EXISTS (SELECT 1 FROM users WHERE role = 'root')
BEGIN SELECT RAISE(ABORT, 'there can be only one root user'); END;

CREATE TABLE sessions (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  device TEXT NOT NULL DEFAULT '',
  created_at INTEGER NOT NULL,
  last_used_at INTEGER NOT NULL,
  expires_at INTEGER NOT NULL
);
CREATE INDEX sessions_user ON sessions(user_id);

CREATE TABLE auth_codes (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  code_challenge TEXT NOT NULL,
  expires_at INTEGER NOT NULL
);

CREATE TABLE links (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  kind TEXT NOT NULL CHECK (kind IN ('invite','reset','passkey')),
  expires_at INTEGER NOT NULL
);
CREATE INDEX links_user ON links(user_id, kind);

CREATE TABLE challenges (
  id TEXT PRIMARY KEY,
  kind TEXT NOT NULL,
  user_id TEXT REFERENCES users(id) ON DELETE CASCADE,
  data TEXT NOT NULL,
  expires_at INTEGER NOT NULL
);

CREATE TABLE passkeys (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  name TEXT NOT NULL,
  public_key TEXT NOT NULL,
  counter INTEGER NOT NULL DEFAULT 0,
  transports TEXT,
  created_at INTEGER NOT NULL,
  last_used_at INTEGER
);
CREATE INDEX passkeys_user ON passkeys(user_id);

CREATE TABLE recovery_codes (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  code_hash TEXT NOT NULL,
  used_at INTEGER
);
CREATE INDEX recovery_user ON recovery_codes(user_id);

CREATE TABLE friendships (
  requester_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  addressee_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  status TEXT NOT NULL CHECK (status IN ('pending','accepted')),
  created_at INTEGER NOT NULL,
  PRIMARY KEY (requester_id, addressee_id)
);
CREATE UNIQUE INDEX friendships_pair ON friendships(min(requester_id, addressee_id), max(requester_id, addressee_id));
CREATE INDEX friendships_addressee ON friendships(addressee_id);

CREATE TABLE login_attempts (
  key TEXT NOT NULL,
  at INTEGER NOT NULL
);
CREATE INDEX login_attempts_key ON login_attempts(key, at);

CREATE TABLE settings (
  key TEXT PRIMARY KEY,
  value TEXT NOT NULL
);
