import { describe, expect, it } from 'vitest';
import { api, createUser, run } from './helpers';

type User = Awaited<ReturnType<typeof createUser>>;

const add = (from: User, to: User) => api(`/api/friends/${to.id}`, { method: 'POST', token: from.token });
const lists = async (user: User) => (await api('/api/friends', { token: user.token })).body;
const names = (people: { username: string }[]) => people.map((person) => person.username);
const search = (user: User, q: string) => api(`/api/users/search?q=${encodeURIComponent(q)}`, { token: user.token });

describe('friends', () => {
  it('goes from request to friendship and back', async () => {
    const ana = await createUser({ username: 'ana' });
    const bia = await createUser({ username: 'bia' });
    await add(ana, bia);
    await add(ana, bia);
    expect(names((await lists(ana)).outgoing)).toEqual(['bia']);
    expect(names((await lists(bia)).incoming)).toEqual(['ana']);
    expect((await api('/api/me', { token: bia.token })).body.pendingRequests).toBe(1);
    await add(bia, ana);
    expect(await lists(ana)).toMatchObject({ incoming: [], outgoing: [], friends: [{ username: 'bia' }] });
    expect(names((await lists(bia)).friends)).toEqual(['ana']);
    await api(`/api/friends/${ana.id}`, { method: 'DELETE', token: bia.token });
    expect((await lists(ana)).friends).toEqual([]);
  });

  it('refuses oneself and unknown people', async () => {
    const solo = await createUser();
    expect((await add(solo, solo)).body).toEqual({ error: 'invalid_friend' });
    expect((await add(solo, { ...solo, id: 'missing' })).status).toBe(404);
  });
});

describe('search', () => {
  it('matches the start of the username, literally', async () => {
    const me = await createUser({ username: 'seeker' });
    await createUser({ username: 'sea_lion' });
    await createUser({ username: 'seaxlion' });
    const off = await createUser({ username: 'sea_off' });
    await run('UPDATE users SET disabled = 1 WHERE id = ?', off.id);
    await createUser({ username: 'sea_pending', key: null });
    expect(names((await search(me, 'SEA_')).body)).toEqual(['sea_lion']);
    expect(names((await search(me, 'see')).body)).toEqual([]);
    expect((await search(me, 'sea%')).body).toEqual([]);
    expect((await search(me, 'se')).body).toEqual({ error: 'invalid_query' });
  });

  it('is limited per account', async () => {
    const me = await createUser();
    for (let i = 0; i < 60; i++) expect((await search(me, 'abc')).status).toBe(200);
    expect((await search(me, 'abc')).status).toBe(429);
  });
});
