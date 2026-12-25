import { Hono, type Context } from 'hono';
import { html } from 'hono/html';
import type { HtmlEscapedString } from 'hono/utils/html';
import { PKCE_CHALLENGE } from './codes';
import { languageOf, textsOf, type Language, type Texts } from './i18n';
import { registrationOpen } from './settings';
import type { AppEnv } from './types';

const HEADERS = {
  'content-security-policy': "default-src 'self'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'",
  'referrer-policy': 'no-referrer',
  'cache-control': 'no-store',
  'x-content-type-options': 'nosniff',
};

type Html = HtmlEscapedString | Promise<HtmlEscapedString>;

const PRISM = ['#df6277', '#fb9168', '#f3db6c', '#99cd61', '#7ab392', '#4b7cbc', '#6f488c'];

const send = (c: Context<AppEnv>, language: Language, view: string, title: string, content: Html, status: 200 | 400 | 403 = 200) =>
  c.html(
    html`<!DOCTYPE html>
<html lang="${language}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${title} - Crow's Modpack Manager</title>
<link rel="icon" href="/vendor/icon.png">
<link rel="stylesheet" href="/style.css">
<script src="/vendor/simplewebauthn.js" defer></script>
<script type="module" src="/page.js"></script>
</head>
<body data-view="${view}" data-errors="${JSON.stringify(textsOf(language).errors)}">
<main>
<img src="/vendor/icon.png" alt="">
<h1>${title}</h1>
${content}
<p class="error" role="alert" hidden></p>
</main>
<div class="prism">${PRISM.map((color) => html`<svg viewBox="0 0 1 1" preserveAspectRatio="none"><rect width="1" height="1" fill="${color}"/></svg>`)}</div>
<footer>Birb Labs</footer>
</body>
</html>`,
    status,
    HEADERS,
  );

const field = (label: string, name: string, type = 'text', autocomplete = 'off', hint = '', required = true) => html`<label>${label}
<input name="${name}" type="${type}" autocomplete="${autocomplete}" ${required ? 'required' : ''}>
${hint ? html`<small>${hint}</small>` : ''}</label>`;

const newPasswordFields = (texts: Texts, label: string) =>
  html`${field(label, 'password', 'password', 'new-password', texts.passwordHint)}${field(texts.confirmPassword, 'confirm', 'password', 'new-password')}`;

const context = (c: Context<AppEnv>) => {
  const language = languageOf(c.req.query('lang'), c.req.header('accept-language'));
  return { language, texts: textsOf(language) };
};

const loginQuery = (c: Context<AppEnv>, language: Language) => {
  const { challenge = '', state = '', port = '' } = c.req.query();
  const valid = PKCE_CHALLENGE.test(challenge) && /^[\w-]{1,128}$/.test(state) && /^\d{4,5}$/.test(port)
    && Number(port) >= 1024 && Number(port) <= 65535;
  return valid ? new URLSearchParams({ challenge, state, port, lang: language }).toString() : null;
};

const invalid = (c: Context<AppEnv>) => {
  const { language, texts } = context(c);
  return send(c, language, 'invalid', texts.invalidTitle, html`<p>${texts.invalidText}</p>`, 400);
};

export const pages = new Hono<AppEnv>();

pages.get('/authorize', async (c) => {
  const { language, texts } = context(c);
  const query = loginQuery(c, language);
  if (!query) return invalid(c);
  return send(
    c,
    language,
    'authorize',
    texts.signIn,
    html`<form method="post" id="login">
${field(texts.identifier, 'identifier', 'text', 'username webauthn')}
${field(texts.password, 'password', 'password', 'current-password')}
<button>${texts.next}</button>
</form>
<form method="post" id="second" hidden>
<h2>${texts.secondStep}</h2>
<div id="totp">
${field(texts.code, 'code', 'text', 'one-time-code', '', false)}
</div>
${field(texts.recovery, 'recovery', 'text', 'off', '', false)}
<button>${texts.verify}</button>
</form>
<button type="button" class="ghost" id="passkey">${texts.usePasskey}</button>
${(await registrationOpen(c.env.DB)) ? html`<a id="register" href="/register?${query}">${texts.createAccount}</a>` : ''}
<p id="done" hidden>${texts.returning}</p>`,
  );
});

pages.get('/register', async (c) => {
  const { language, texts } = context(c);
  if (!loginQuery(c, language)) return invalid(c);
  if (!(await registrationOpen(c.env.DB))) {
    return send(c, language, 'invalid', texts.closedTitle, html`<p>${texts.closedText}</p>`, 403);
  }
  return send(
    c,
    language,
    'register',
    texts.createAccount,
    html`<form method="post" id="create">
${field(texts.username, 'username', 'text', 'username', texts.usernameHint)}
${field(texts.email, 'email', 'email', 'email')}
${newPasswordFields(texts, texts.password)}
<button>${texts.createAccount}</button>
</form>
<p id="done" hidden>${texts.returning}</p>`,
  );
});

const passwordPage = (title: 'inviteTitle' | 'resetTitle') => (c: Context<AppEnv>) => {
  const { language, texts } = context(c);
  return send(
    c,
    language,
    'password',
    texts[title],
    html`<form method="post" id="set-password">
${newPasswordFields(texts, texts.newPassword)}
<button>${texts.savePassword}</button>
</form>
<p id="done" hidden>${texts.passwordSaved}</p>`,
  );
};

pages.get('/invite', passwordPage('inviteTitle'));
pages.get('/reset', passwordPage('resetTitle'));

pages.get('/passkey', (c) => {
  const { language, texts } = context(c);
  return send(
    c,
    language,
    'passkey',
    texts.passkeyTitle,
    html`<form method="post" id="add-passkey">
<p>${texts.passkeyEffect}</p>
${field(texts.passkeyName, 'name', 'text', 'off', '', false)}
<button>${texts.addPasskey}</button>
</form>
<p id="done" hidden>${texts.passkeyAdded}</p>
<div id="codes" hidden>
<p>${texts.saveCodes}</p>
<pre id="code-list"></pre>
</div>`,
  );
});
