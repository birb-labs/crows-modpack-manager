import { Buffer } from 'node:buffer';
import { Hono } from 'hono';
import { canSee, peopleWhere, personOf, visibleUser } from '../people';
import { checkRate, recordAttempt } from '../ratelimit';
import { requireAuth } from '../session';
import type { AppEnv } from '../types';
import { profileOf, visibilityOf } from '../users';
import { ApiError, now } from '../util';

export const friends = new Hono<AppEnv>();

friends.get('/users/search', requireAuth, async (c) => {
  const query = (c.req.query('q') ?? '').trim();
  if (query.length < 3) throw new ApiError(400, 'invalid_query');
  const attempts = [`search:${c.var.userId}`];
  await checkRate(c.env.DB, attempts, 60);
  await recordAttempt(c.env.DB, attempts);
  const prefix = `${query.replace(/[\\%_]/g, '\\$&')}%`;
  const users = await peopleWhere(c.env.DB, "password_hash IS NOT NULL AND id <> ? AND username LIKE ? ESCAPE '\\'", c.var.userId, prefix);
  return c.json(users.slice(0, 10).map((user) => personOf(user, 'stranger')));
});

friends.get('/users/:id', requireAuth, async (c) => {
  const { user, relationship } = await visibleUser(c.env.DB, c.var.userId, c.req.param('id'));
  const visibility = visibilityOf(user);
  const profile = Object.fromEntries(
    Object.entries(profileOf(user)).map(([field, value]) => [field, canSee(visibility[field]!, relationship) ? value : '']),
  );
  return c.json({ person: personOf(user, relationship), profile });
});

friends.get('/users/:id/avatar', requireAuth, async (c) => {
  const { user, relationship } = await visibleUser(c.env.DB, c.var.userId, c.req.param('id'));
  if (!personOf(user, relationship).avatarVersion) throw new ApiError(404, 'not_found');
  const row = await c.env.DB.prepare('SELECT avatar FROM users WHERE id = ?').bind(user.id).first<{ avatar: string }>();
  return c.body(new Uint8Array(Buffer.from(row!.avatar, 'base64')), 200, { 'content-type': 'image/png', 'cache-control': 'private, no-cache' });
});

friends.get('/friends', requireAuth, async (c) => {
  const me = c.var.userId;
  const inState = (column: string, other: string, status: string) =>
    peopleWhere(c.env.DB, `id IN (SELECT ${column} FROM friendships WHERE ${other} = ? AND status = '${status}')`, me);
  const [sent, received, incoming, outgoing] = await Promise.all([
    inState('addressee_id', 'requester_id', 'accepted'),
    inState('requester_id', 'addressee_id', 'accepted'),
    inState('requester_id', 'addressee_id', 'pending'),
    inState('addressee_id', 'requester_id', 'pending'),
  ]);
  return c.json({
    friends: [...sent, ...received].sort((a, b) => a.username.localeCompare(b.username)).map((user) => personOf(user, 'friend')),
    incoming: incoming.map((user) => personOf(user, 'stranger')),
    outgoing: outgoing.map((user) => personOf(user, 'stranger')),
  });
});

friends.post('/friends/:id', requireAuth, async (c) => {
  const me = c.var.userId;
  const other = c.req.param('id');
  if (other === me) throw new ApiError(400, 'invalid_friend');
  await visibleUser(c.env.DB, me, other);
  const accepted = await c.env.DB.prepare(
    "UPDATE friendships SET status = 'accepted' WHERE requester_id = ? AND addressee_id = ? AND status = 'pending' RETURNING status",
  )
    .bind(other, me)
    .first();
  if (!accepted) {
    await c.env.DB.prepare("INSERT OR IGNORE INTO friendships (requester_id, addressee_id, status, created_at) VALUES (?, ?, 'pending', ?)")
      .bind(me, other, now())
      .run();
  }
  return c.body(null, 204);
});

friends.delete('/friends/:id', requireAuth, async (c) => {
  await c.env.DB.prepare('DELETE FROM friendships WHERE (requester_id = ?1 AND addressee_id = ?2) OR (requester_id = ?2 AND addressee_id = ?1)')
    .bind(c.var.userId, c.req.param('id'))
    .run();
  return c.body(null, 204);
});
