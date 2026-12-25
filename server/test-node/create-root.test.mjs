import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { join } from 'node:path';
import { test } from 'node:test';

const script = join(import.meta.dirname, '..', 'scripts', 'create-root.mjs');
const { WRANGLER, ...inherited } = process.env;
const run = (args, env = {}) =>
  spawnSync(process.execPath, [script, '--username', 'someone', '--email', 'someone@example.com', ...args], {
    encoding: 'utf8',
    env: { ...inherited, ...env },
    input: '',
  });

test('a remote server has to be named, so nothing is sent to another one', () => {
  const result = run(['--remote'], { WRANGLER: '/nonexistent/wrangler' });
  assert.equal(result.status, 1);
  assert.match(result.stderr, /--origin/);
});

test('runs the wrangler of the project, without one on the PATH', () => {
  const result = run(['--config', '/nonexistent/wrangler.jsonc'], { PATH: '' });
  assert.notEqual(result.status, 0);
  assert.doesNotMatch(result.stderr, /spawnSync \S*wrangler\S* ENOENT/);
});
