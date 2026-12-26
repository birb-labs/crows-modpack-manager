import {
  generateAuthenticationOptions,
  generateRegistrationOptions,
  verifyAuthenticationResponse,
  verifyRegistrationResponse,
  type AuthenticationResponseJSON,
  type RegistrationResponseJSON,
} from '@simplewebauthn/server';
import { isoUint8Array } from '@simplewebauthn/server/helpers';
import { Hono } from 'hono';
import { issueCode, PKCE_CHALLENGE } from '../codes';
import { consumeLink, createLink, findLink } from '../links';
import { issueRecoveryCodes, secondFactors } from '../mfa';
import { takeAttempt } from '../ratelimit';
import { requireAuth, requirePassword } from '../session';
import { mfaRequired } from '../settings';
import type { AppEnv, Env } from '../types';
import { loadUser } from '../users';
import { ApiError, b64url, clientIp, fromB64url, now, randomToken, readBody, sha256 } from '../util';
import { ISSUER } from './mfa';

const CHALLENGE_LIFETIME = 5 * 60_000;

const relyingParty = (env: Env, requestUrl: string) => {
  const url = new URL(requestUrl);
  const origin = url.hostname === 'localhost' ? url.origin : new URL(env.SITE_ORIGIN).origin;
  return { id: new URL(origin).hostname, origin };
};

const storeChallenge = (db: D1Database, id: string, kind: string, userId: string | null, data: string) =>
  db.batch([
    db.prepare('DELETE FROM challenges WHERE id = ? OR expires_at < ?').bind(id, now()),
    db.prepare('INSERT INTO challenges (id, kind, user_id, data, expires_at) VALUES (?, ?, ?, ?, ?)')
      .bind(id, kind, userId, data, now() + CHALLENGE_LIFETIME),
  ]);

const takeChallenge = async (db: D1Database, id: string, kind: string) => {
  const row = await db.prepare('DELETE FROM challenges WHERE id = ? AND kind = ? RETURNING data, expires_at')
    .bind(id, kind)
    .first<{ data: string; expires_at: number }>();
  if (!row || row.expires_at < now()) throw new ApiError(401, 'login_expired');
  return row.data;
};

export const passkeys = new Hono<AppEnv>();

passkeys.post('/me/passkeys/link', requireAuth, async (c) => {
  await requirePassword(c, (await readBody(c.req)).text('key'));
  return c.json({ url: `${c.env.SITE_ORIGIN}/passkey#${await createLink(c.env.DB, c.var.userId, 'passkey')}` });
});

passkeys.post('/me/passkeys/:id/delete', requireAuth, async (c) => {
  await requirePassword(c, (await readBody(c.req)).text('key'));
  const factors = await secondFactors(c.env.DB, c.var.userId);
  const last = !factors.totp && factors.passkeys.length === 1 && factors.passkeys[0] === c.req.param('id');
  if (last && (await mfaRequired(c.env.DB))) throw new ApiError(403, 'mfa_required');
  const removed = await c.env.DB.prepare('DELETE FROM passkeys WHERE id = ? AND user_id = ? RETURNING id')
    .bind(c.req.param('id'), c.var.userId)
    .first();
  if (!removed) throw new ApiError(404, 'not_found');
  return c.body(null, 204);
});

export const webPasskeys = new Hono<AppEnv>();

webPasskeys.post('/passkey/register/options', async (c) => {
  const link = await findLink(c.env.DB, (await readBody(c.req)).text('token'), ['passkey']);
  const user = await loadUser(c.env.DB, link.userId);
  const existing = await c.env.DB.prepare('SELECT id FROM passkeys WHERE user_id = ?').bind(user.id).all<{ id: string }>();
  const options = await generateRegistrationOptions({
    rpName: ISSUER,
    rpID: relyingParty(c.env, c.req.url).id,
    userName: user.username,
    userID: isoUint8Array.fromUTF8String(user.id),
    attestationType: 'none',
    excludeCredentials: existing.results.map((passkey) => ({ id: passkey.id })),
    authenticatorSelection: { residentKey: 'required', userVerification: 'required' },
  });
  await storeChallenge(c.env.DB, `register:${link.id}`, 'passkey-register', user.id, options.challenge);
  return c.json(options);
});

webPasskeys.post('/passkey/register/verify', async (c) => {
  const body = await readBody(c.req);
  const link = await findLink(c.env.DB, body.text('token'), ['passkey']);
  const expectedChallenge = await takeChallenge(c.env.DB, `register:${link.id}`, 'passkey-register');
  const rp = relyingParty(c.env, c.req.url);
  const result = await verifyRegistrationResponse({
    response: body.raw.response as RegistrationResponseJSON,
    expectedChallenge,
    expectedOrigin: rp.origin,
    expectedRPID: rp.id,
    requireUserVerification: true,
  }).catch(() => null);
  if (!result?.verified) throw new ApiError(400, 'invalid_passkey');
  const { credential } = result.registrationInfo;
  await consumeLink(c.env.DB, link.id);
  await c.env.DB.prepare('INSERT INTO passkeys (id, user_id, name, public_key, counter, transports, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)')
    .bind(
      credential.id,
      link.userId,
      body.text('name').trim().slice(0, 40) || 'Passkey',
      b64url(credential.publicKey),
      credential.counter,
      JSON.stringify(credential.transports ?? []),
      now(),
    )
    .run();
  // From now on the password alone does not sign in: without codes, losing this passkey locks the account
  const first = await c.env.DB.prepare(
    'SELECT totp_enabled = 0 AND (SELECT COUNT(*) FROM passkeys WHERE user_id = ?1) = 1 AS yes FROM users WHERE id = ?1',
  )
    .bind(link.userId)
    .first<{ yes: number }>();
  return c.json({ ok: true, recoveryCodes: first?.yes ? await issueRecoveryCodes(c.env.DB, link.userId) : undefined });
});

webPasskeys.post('/passkey/login/options', async (c) => {
  const options = await generateAuthenticationOptions({ rpID: relyingParty(c.env, c.req.url).id, userVerification: 'required' });
  const challengeId = randomToken(18);
  await storeChallenge(c.env.DB, await sha256(challengeId), 'passkey-login', null, options.challenge);
  return c.json({ options, challengeId });
});

webPasskeys.post('/passkey/login/verify', async (c) => {
  const body = await readBody(c.req);
  const challenge = body.text('challenge');
  if (!PKCE_CHALLENGE.test(challenge)) throw new ApiError(400, 'invalid_challenge');
  const refund = await takeAttempt(c.env.DB, [`ip:${clientIp(c.req.raw)}`]);
  const expectedChallenge = await takeChallenge(c.env.DB, await sha256(body.text('challengeId')), 'passkey-login');
  const response = body.raw.response as AuthenticationResponseJSON | undefined;
  const passkey = await c.env.DB.prepare('SELECT id, user_id, public_key, counter, transports FROM passkeys WHERE id = ?')
    .bind(response?.id ?? '')
    .first<{ id: string; user_id: string; public_key: string; counter: number; transports: string | null }>();
  const rp = relyingParty(c.env, c.req.url);
  const result = passkey
    ? await verifyAuthenticationResponse({
        response: response!,
        expectedChallenge,
        expectedOrigin: rp.origin,
        expectedRPID: rp.id,
        requireUserVerification: true,
        credential: {
          id: passkey.id,
          publicKey: fromB64url(passkey.public_key),
          counter: passkey.counter,
          transports: JSON.parse(passkey.transports ?? '[]'),
        },
      }).catch(() => null)
    : null;
  const user = passkey ? await loadUser(c.env.DB, passkey.user_id) : null;
  if (!passkey || !result?.verified || user!.disabled) {
    throw new ApiError(401, 'invalid_passkey');
  }
  await refund();
  await c.env.DB.prepare('UPDATE passkeys SET counter = ?, last_used_at = ? WHERE id = ?')
    .bind(result.authenticationInfo.newCounter, now(), passkey.id)
    .run();
  return c.json({ code: await issueCode(c.env.DB, passkey.user_id, challenge) });
});
