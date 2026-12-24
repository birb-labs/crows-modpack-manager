import { Hono } from 'hono';
import { info } from './routes/info';
import { me } from './routes/me';
import { token } from './routes/token';
import { webLogin } from './routes/web-login';
import type { AppEnv } from './types';
import { ApiError } from './util';

const app = new Hono<AppEnv>();

app.route('/api', info);
app.route('/api', token);
app.route('/api', me);
app.route('/web', webLogin);
app.notFound((c) => c.json({ error: 'not_found' }, 404));
app.onError((error, c) => {
  if (error instanceof ApiError) return c.json({ error: error.code }, error.status);
  console.error(error);
  return c.json({ error: 'server_error' }, 500);
});

export default app;
