export const registrationOpen = async (db: D1Database) =>
  (await db.prepare("SELECT value FROM settings WHERE key = 'registration'").first<{ value: string }>())?.value === 'open';

export const setRegistration = (db: D1Database, open: boolean) =>
  db.prepare("INSERT INTO settings (key, value) VALUES ('registration', ?1) ON CONFLICT (key) DO UPDATE SET value = ?1")
    .bind(open ? 'open' : 'closed')
    .run();
