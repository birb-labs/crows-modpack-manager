export const registrationOpen = async (db: D1Database) =>
  (await db.prepare("SELECT value FROM settings WHERE key = 'registration'").first<{ value: string }>())?.value === 'open';

export const setRegistration = (db: D1Database, open: boolean) =>
  db.prepare("INSERT INTO settings (key, value) VALUES ('registration', ?1) ON CONFLICT (key) DO UPDATE SET value = ?1")
    .bind(open ? 'open' : 'closed')
    .run();

export const mfaRequired = async (db: D1Database) =>
  (await db.prepare("SELECT value FROM settings WHERE key = 'require_mfa'").first<{ value: string }>())?.value === 'on';

export const setMfaRequired = (db: D1Database, on: boolean) =>
  db.prepare("INSERT INTO settings (key, value) VALUES ('require_mfa', ?1) ON CONFLICT (key) DO UPDATE SET value = ?1")
    .bind(on ? 'on' : 'off')
    .run();
