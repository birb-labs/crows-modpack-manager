#!/usr/bin/env node
// Creates the root account, or gives a locked out root a new password link.
import { execFileSync } from 'node:child_process';
import { createHash, pbkdf2Sync, randomBytes, randomUUID } from 'node:crypto';
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { parseArgs } from 'node:util';

const { values: options } = parseArgs({
  options: {
    username: { type: 'string' },
    email: { type: 'string' },
    remote: { type: 'boolean', default: false },
    origin: { type: 'string' },
    config: { type: 'string' },
    'password-stdin': { type: 'boolean', default: false },
  },
});

const fail = (message) => {
  console.error(message);
  process.exit(1);
};

const { username = '', email = '' } = options;
if (!/^[a-z0-9_.-]{3,24}$/i.test(username)) fail('--username: 3 to 24 letters, digits, dot, dash or underscore');
if (email.length > 254 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) fail('--email: invalid address');

const password = options['password-stdin'] ? readFileSync(0, 'utf8').replace(/\r?\n$/, '') : null;
if (password !== null && (password.length < 8 || password.length > 128)) fail('The password needs 8 to 128 characters');

const origin = options.origin ?? (options.remote ? 'https://crows.birblabs.com' : 'http://localhost:8787');
const wrangler = process.env.WRANGLER ?? 'wrangler';
const quote = (text) => `'${text.replaceAll("'", "''")}'`;

const d1 = (args) => {
  const config = options.config ? ['--config', options.config] : [];
  return execFileSync(wrangler, ['d1', 'execute', 'crows', options.remote ? '--remote' : '--local', '--yes', ...config, ...args], {
    encoding: 'utf8',
    stdio: ['ignore', 'pipe', 'inherit'],
  });
};

const query = d1(['--json', '--command', "SELECT id, username FROM users WHERE role = 'root'"]);
const root = JSON.parse(query.slice(query.indexOf('[')))[0].results[0];
const id = root?.id ?? randomUUID();
const token = randomBytes(32).toString('base64url');
const linkId = createHash('sha256').update(token).digest('base64url');
const now = Date.now();

const statements = root
  ? [
      `UPDATE users SET totp_secret = NULL, totp_enabled = 0 WHERE id = ${quote(id)};`,
      `DELETE FROM passkeys WHERE user_id = ${quote(id)};`,
      `DELETE FROM recovery_codes WHERE user_id = ${quote(id)};`,
      `DELETE FROM sessions WHERE user_id = ${quote(id)};`,
    ]
  : [`INSERT INTO users (id, username, email, role, created_at) VALUES (${quote(id)}, ${quote(username)}, ${quote(email)}, 'root', ${now});`];
statements.push(
  `DELETE FROM links WHERE user_id = ${quote(id)};`,
  `INSERT INTO links (id, user_id, kind, expires_at) VALUES (${quote(linkId)}, ${quote(id)}, 'reset', ${now + 86_400_000});`,
);

const folder = mkdtempSync(join(tmpdir(), 'crows-root-'));
try {
  const file = join(folder, 'root.sql');
  writeFileSync(file, statements.join('\n'), { mode: 0o600 });
  d1(['--file', file]);
} finally {
  rmSync(folder, { recursive: true, force: true });
}

console.log(root ? `Root "${root.username}" already existed: two-step verification removed and sessions ended.` : `Root "${username}" created.`);

if (password === null) {
  console.log(`Set the password within 24 hours: ${origin}/reset#${token}`);
} else {
  const salt = randomBytes(16);
  const key = pbkdf2Sync(password.normalize('NFC'), salt, 600_000, 32, 'sha256');
  const response = await fetch(`${origin}/web/link`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ token, key: key.toString('base64url'), salt: salt.toString('base64url') }),
  });
  if (!response.ok) fail(`The server refused the password (${response.status}). Open ${origin}/reset#${token}`);
  console.log('Password set.');
}
