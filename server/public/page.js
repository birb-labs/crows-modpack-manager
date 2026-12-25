import { DEFAULT_ITERATIONS, deriveKey, newSalt } from './kdf.js';

const errors = JSON.parse(document.body.dataset.errors);
const alertBox = document.querySelector('.error');
const query = new URLSearchParams(location.search);
const token = location.hash.slice(1);
const byId = (id) => document.getElementById(id);

const failure = (code) => Object.assign(new Error(code), { code });

const post = async (path, body) => {
  const response = await fetch(path, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body) });
  const text = await response.text();
  const result = text ? JSON.parse(text) : {};
  if (!response.ok) throw failure(result.error);
  return result;
};

const run = async (action) => {
  const buttons = document.querySelectorAll('button');
  alertBox.hidden = true;
  buttons.forEach((button) => (button.disabled = true));
  try {
    await action();
  } catch (error) {
    alertBox.textContent = errors[error.code] ?? errors.server_error;
    alertBox.hidden = false;
  } finally {
    buttons.forEach((button) => (button.disabled = false));
  }
};

const onSubmit = (id, action) =>
  byId(id)?.addEventListener('submit', (event) => {
    event.preventDefault();
    run(() => action(Object.fromEntries(new FormData(event.target))));
  });

const finish = () => {
  document.querySelectorAll('form, button, #register, h2').forEach((element) => (element.hidden = true));
  byId('done').hidden = false;
};

const returnToApp = (code) => {
  finish();
  const port = Number(query.get('port'));
  location.assign(`http://127.0.0.1:${port}/callback?${new URLSearchParams({ code, state: query.get('state') })}`);
};

const newCredentials = async ({ password, confirm }) => {
  if (password.length < 8 || password.length > 128) throw failure('invalid_password');
  if (password !== confirm) throw failure('password_mismatch');
  const salt = newSalt();
  return { salt, key: await deriveKey(password, salt, DEFAULT_ITERATIONS) };
};

const signIn = async (identifier, key) => {
  const result = await post('/web/login', { identifier, key, challenge: query.get('challenge') });
  if (result.code) return returnToApp(result.code);
  byId('login').hidden = true;
  byId('second').hidden = false;
  byId('totp').hidden = !result.mfa.totp;
  byId('second').dataset.ticket = result.mfa.ticket;
  byId('passkey').hidden = !result.mfa.passkey;
};

onSubmit('login', async ({ identifier, password }) => {
  const { salt, iterations } = await post('/web/prelogin', { identifier });
  await signIn(identifier, await deriveKey(password, salt, iterations));
});

onSubmit('second', async ({ code, recovery }) => {
  const { ticket } = byId('second').dataset;
  returnToApp((await post('/web/mfa', { ticket, code: code.replace(/\s/g, ''), recovery: recovery.trim() })).code);
});

onSubmit('create', async (form) => {
  const { username, email } = form;
  const credentials = await newCredentials(form);
  await post('/web/register', { username, email, ...credentials });
  await post('/web/login', { identifier: username, key: credentials.key, challenge: query.get('challenge') })
    .then((result) => returnToApp(result.code));
});

onSubmit('set-password', async (form) => {
  await post('/web/link', { token, ...(await newCredentials(form)) });
  finish();
});

const ceremony = async (start, optionsJSON) => {
  try {
    return await window.SimpleWebAuthnBrowser[start]({ optionsJSON });
  } catch {
    throw failure('passkey_cancelled');
  }
};

onSubmit('add-passkey', async ({ name }) => {
  const options = await post('/web/passkey/register/options', { token });
  const response = await ceremony('startRegistration', options);
  const { recoveryCodes } = await post('/web/passkey/register/verify', { token, name, response });
  finish();
  if (recoveryCodes) {
    byId('code-list').textContent = recoveryCodes.join('\n');
    byId('codes').hidden = false;
  }
});

byId('passkey')?.addEventListener('click', () =>
  run(async () => {
    const { options, challengeId } = await post('/web/passkey/login/options', {});
    const response = await ceremony('startAuthentication', options);
    returnToApp((await post('/web/passkey/login/verify', { challengeId, response, challenge: query.get('challenge') })).code);
  }),
);
