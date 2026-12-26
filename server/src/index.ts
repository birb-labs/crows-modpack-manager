import { Hono } from 'hono';
import { admin } from './routes/admin';
import { curseforge } from './routes/curseforge';
import { friends } from './routes/friends';
import { info } from './routes/info';
import { webLinks } from './routes/links';
import { me } from './routes/me';
import { mfa, webMfa } from './routes/mfa';
import { passkeys, webPasskeys } from './routes/passkeys';
import { profile } from './routes/profile';
import { token } from './routes/token';
import { webLogin } from './routes/web-login';
import type { AppEnv } from './types';
import { pages } from './pages';
import { ApiError } from './util';

const app = new Hono<AppEnv>();

app.route('/api', info);
app.route('/api', token);
app.route('/api', me);
app.route('/api', mfa);
app.route('/api', passkeys);
app.route('/web', webLogin);
app.route('/web', webMfa);
app.route('/web', webPasskeys);
app.route('/web', webLinks);
app.route('/api', admin);
app.route('/api', profile);
app.route('/api', friends);
app.route('/api/curseforge', curseforge);
app.route('/', pages);
app.notFound((c) => c.json({ error: 'not_found' }, 404));
app.onError((error, c) => {
  if (error instanceof ApiError) return c.json({ error: error.code }, error.status);
  console.error(error);
  return c.json({ error: 'server_error' }, 500);
});

export default app;
