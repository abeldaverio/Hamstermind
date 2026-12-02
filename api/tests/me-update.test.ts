import { randomUUID } from 'node:crypto';
import { afterAll, beforeEach, describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { db } from '../src/db.js';
import { MeSchema } from '../src/schemas/me.js';

/** Real database, same prefix-cleanup contract as the other handler suites. */
const EMAIL_PREFIX = 'patch-test-';
const PSEUDO_PREFIX = 'patchtest';

const PASSWORD = 'password1';
const EMAIL = `${EMAIL_PREFIX}mine@example.test`;
const PSEUDO = `${PSEUDO_PREFIX}-mine`;
/** A second account, so "already used by somebody else" is a real clash. */
const OTHER_EMAIL = `${EMAIL_PREFIX}other@example.test`;
const OTHER_PSEUDO = `${PSEUDO_PREFIX}-other`;

const app = createApp({ mock: false });

let userId = '';
let token = '';

const json = (method: string, body: unknown) => ({
  method,
  headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` },
  body: JSON.stringify(body),
});

const patch = (body: unknown) => app.request('/me', json('PATCH', body));
const remove = (body: unknown) => app.request('/me', json('DELETE', body));
const get = (t = token) => app.request('/me', { headers: { authorization: `Bearer ${t}` } });

const login = (email: string, password: string) =>
  app.request('/auth/login', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ email, password }),
  });

async function register(email: string, pseudo: string) {
  const res = await app.request('/auth/register', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ email, pseudo, password: PASSWORD }),
  });
  expect(res.status).toBe(201);
  return (await res.json()) as { token: string; user: { id: string } };
}

async function wipe() {
  await db
    .deleteFrom('user')
    .where((eb) =>
      eb.or([
        eb('email', 'like', `${EMAIL_PREFIX}%`),
        eb('pseudo', 'like', `${PSEUDO_PREFIX}%`),
      ]),
    )
    .execute();
}

beforeEach(async () => {
  await wipe();
  const mine = await register(EMAIL, PSEUDO);
  userId = mine.user.id;
  token = mine.token;
  await register(OTHER_EMAIL, OTHER_PSEUDO);
});

afterAll(async () => {
  await wipe();
  await db.destroy();
});

/** The row as stored, to prove what was and was not written. */
const stored = () =>
  db
    .selectFrom('user')
    .select(['pseudo', 'email', 'showcase_title', 'pack_credit', 'password_hash'])
    .where('id', '=', userId)
    .executeTakeFirstOrThrow();

describe('PATCH /me', () => {
  it('returns the same shape as GET /me', async () => {
    const res = await patch({ showcase_title: 'My legendaries' });
    expect(res.status).toBe(200);

    const body = await res.json();
    const parsed = MeSchema.safeParse(body);
    expect(parsed.error?.issues ?? []).toEqual([]);
    expect(body).toEqual(MeSchema.parse(await (await get()).json()));
  });

  it('writes only the field that was sent', async () => {
    const res = await patch({ showcase_title: 'x' });
    expect(res.status).toBe(200);

    const row = await stored();
    expect(row.showcase_title).toBe('x');
    expect(row.email).toBe(EMAIL);
    expect(row.pseudo).toBe(PSEUDO);
  });

  it('clears the title on an explicit null, and does not confuse it with absent', async () => {
    await patch({ showcase_title: 'x' });
    expect((await patch({ showcase_title: null })).status).toBe(200);
    expect((await stored()).showcase_title).toBeNull();

    // Absent is not null: this must leave the (now null) title alone and only
    // touch the pseudo.
    await patch({ showcase_title: 'back' });
    await patch({ pseudo: `${PSEUDO_PREFIX}-renamed` });
    const row = await stored();
    expect(row.showcase_title).toBe('back');
    expect(row.pseudo).toBe(`${PSEUDO_PREFIX}-renamed`);
  });

  it('rejects an empty body with 422 rather than a 200 that writes nothing', async () => {
    const res = await patch({});
    expect(res.status).toBe(422);
    expect(await res.json()).toMatchObject({ code: 'VALIDATION_ERROR' });
  });

  it('never writes pack_credit, whatever the body asks for', async () => {
    const before = (await stored()).pack_credit;

    // Alone, the unknown key is stripped and the body becomes empty -> 422.
    expect((await patch({ pack_credit: 99 })).status).toBe(422);

    // Alongside a legal field the request succeeds, and the key is still not
    // written. This is the mass-assignment case the allowlist exists for.
    expect((await patch({ showcase_title: 'x', pack_credit: 99 })).status).toBe(200);

    for (const body of [
      { showcase_title: 'y', last_accrual_at: '1999-01-01T00:00:00Z' },
      { showcase_title: 'z', password_hash: 'pwned' },
      { showcase_title: 'w', id: randomUUID() },
    ]) {
      expect((await patch(body)).status).toBe(200);
    }

    const row = await stored();
    expect(row.pack_credit).toBe(before);
    expect(row.password_hash.startsWith('$argon2')).toBe(true);
    expect(row.password_hash).not.toBe('pwned');
    // The id was not reassigned: the row is still findable by it.
    await expect(stored()).resolves.toBeDefined();
  });

  it('accepts your own unchanged email and pseudo, with 200 and not 409', async () => {
    // The pre-check trap: `select ... where email = ?` finds the caller's own
    // row and answers 409 on a no-op. Postgres does not, which is why there is
    // no pre-check.
    expect((await patch({ email: EMAIL })).status).toBe(200);
    expect((await patch({ pseudo: PSEUDO })).status).toBe(200);
    expect((await patch({ email: EMAIL, pseudo: PSEUDO })).status).toBe(200);
  });

  it('answers 409 for an email or a pseudo another account already holds', async () => {
    const email = await patch({ email: OTHER_EMAIL });
    expect(email.status).toBe(409);
    expect(await email.json()).toMatchObject({ code: 'EMAIL_TAKEN' });

    const pseudo = await patch({ pseudo: OTHER_PSEUDO });
    expect(pseudo.status).toBe(409);
    expect(await pseudo.json()).toMatchObject({ code: 'PSEUDO_TAKEN' });

    // And the failed update wrote nothing.
    const row = await stored();
    expect(row.email).toBe(EMAIL);
    expect(row.pseudo).toBe(PSEUDO);
  });

  it('normalises a renamed pseudo and a changed email to lowercase', async () => {
    const res = await patch({ pseudo: `${PSEUDO_PREFIX}-MiXeD`, email: `${EMAIL_PREFIX}UP@B.com` });
    expect(res.status).toBe(200);

    const body = MeSchema.parse(await res.json());
    expect(body.pseudo).toBe(`${PSEUDO_PREFIX}-mixed`);
    expect(body.email).toBe(`${EMAIL_PREFIX}up@b.com`);
  });

  it('applies the same pseudo rules as registration', async () => {
    for (const bad of ['a b', 'a/b', 'ab', 'a'.repeat(25)]) {
      const res = await patch({ pseudo: bad });
      expect(res.status, bad).toBe(422);
    }
  });

  it('requires current_password for a new one, and rejects a wrong one with 401', async () => {
    const missing = await patch({ new_password: 'brand-new-password' });
    expect(missing.status).toBe(422);
    expect(await missing.json()).toMatchObject({ code: 'VALIDATION_ERROR' });

    const wrong = await patch({ current_password: 'nope', new_password: 'brand-new-password' });
    expect(wrong.status).toBe(401);
    expect(await wrong.json()).toMatchObject({ code: 'INVALID_CREDENTIALS' });

    // 401 before anything was written: the old password still works.
    expect((await login(EMAIL, PASSWORD)).status).toBe(200);
  });

  it('changes the password: the new one logs in, the old one stops working', async () => {
    const NEW = 'a-brand-new-password';
    const before = (await stored()).password_hash;

    const res = await patch({ current_password: PASSWORD, new_password: NEW });
    expect(res.status).toBe(200);
    // The 200 is a profile, not a credential dump.
    expect(await res.text()).not.toContain('$argon2');

    expect((await login(EMAIL, NEW)).status).toBe(200);
    expect((await login(EMAIL, PASSWORD)).status).toBe(401);

    const after = (await stored()).password_hash;
    expect(after.startsWith('$argon2')).toBe(true);
    expect(after).not.toBe(before);
    expect(after).not.toContain(NEW);
  });

  it('rolls nothing back by halves: a wrong current_password leaves the pseudo alone', async () => {
    const res = await patch({
      pseudo: `${PSEUDO_PREFIX}-nope`,
      current_password: 'wrong',
      new_password: 'another-new-password',
    });
    expect(res.status).toBe(401);
    expect((await stored()).pseudo).toBe(PSEUDO);
  });

  it('needs a token, like every protected route', async () => {
    const res = await app.request('/me', {
      method: 'PATCH',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ showcase_title: 'x' }),
    });
    expect(res.status).toBe(401);
  });
});

describe('DELETE /me', () => {
  /** Gives the account one row in each table that cascades from "user". */
  async function fillAccount() {
    const cards = await db.selectFrom('hamsters').select('id').orderBy('id').limit(2).execute();
    const [first, second] = cards as [{ id: string }, { id: string }];

    await db
      .insertInto('collection')
      .values([
        { user_id: userId, hamster_id: first.id, amount: 1 },
        { user_id: userId, hamster_id: second.id, amount: 3 },
      ])
      .execute();
    await db
      .insertInto('showcase_slot')
      .values({ user_id: userId, position: 1, hamster_id: first.id })
      .execute();

    const openingId = randomUUID();
    await db.insertInto('pack_opening').values({ id: openingId, user_id: userId }).execute();
    await db
      .insertInto('pack_opening_card')
      .values({ pack_opening_id: openingId, hamster_id: first.id, was_new: true })
      .execute();

    return openingId;
  }

  const counts = async (openingId: string) => ({
    user: await db
      .selectFrom('user')
      .select((eb) => eb.fn.countAll().as('n'))
      .where('id', '=', userId)
      .executeTakeFirstOrThrow(),
    collection: await db
      .selectFrom('collection')
      .select((eb) => eb.fn.countAll().as('n'))
      .where('user_id', '=', userId)
      .executeTakeFirstOrThrow(),
    showcase: await db
      .selectFrom('showcase_slot')
      .select((eb) => eb.fn.countAll().as('n'))
      .where('user_id', '=', userId)
      .executeTakeFirstOrThrow(),
    openings: await db
      .selectFrom('pack_opening')
      .select((eb) => eb.fn.countAll().as('n'))
      .where('user_id', '=', userId)
      .executeTakeFirstOrThrow(),
    openingCards: await db
      .selectFrom('pack_opening_card')
      .select((eb) => eb.fn.countAll().as('n'))
      .where('pack_opening_id', '=', openingId)
      .executeTakeFirstOrThrow(),
  });

  it('answers 401 for a wrong password and leaves the account standing', async () => {
    const res = await remove({ password: 'not-my-password' });
    expect(res.status).toBe(401);
    expect(await res.json()).toMatchObject({ code: 'INVALID_CREDENTIALS' });

    await expect(stored()).resolves.toBeDefined();
    expect((await get()).status).toBe(200);
  });

  it('answers 422 without a password at all', async () => {
    expect((await remove({})).status).toBe(422);
    await expect(stored()).resolves.toBeDefined();
  });

  it('returns 204 with an empty body and cascades every owned row', async () => {
    const openingId = await fillAccount();

    const before = await counts(openingId);
    expect(Number(before.collection.n)).toBe(2);
    expect(Number(before.showcase.n)).toBe(1);
    expect(Number(before.openings.n)).toBe(1);
    expect(Number(before.openingCards.n)).toBe(1);

    const res = await remove({ password: PASSWORD });
    expect(res.status).toBe(204);
    expect(await res.text()).toBe('');

    // One query per table, which is what proves the cascade rather than
    // assuming it. `pack_opening_card` cascades from `pack_opening`, not from
    // "user" — a second hop that a single-table check would miss.
    const after = await counts(openingId);
    for (const [table, row] of Object.entries(after)) {
      expect(Number(row.n), table).toBe(0);
    }
  });

  it('turns the still-signed token into a 401, never a 500', async () => {
    const stale = token;
    expect((await remove({ password: PASSWORD })).status).toBe(204);

    // A JWT cannot be revoked: this token stays valid for its full 30 days and
    // the only thing that stops it is the row being gone.
    const res = await get(stale);
    expect(res.status).toBe(401);
    expect(await res.json()).toMatchObject({ code: 'INVALID_CREDENTIALS' });

    const patched = await app.request('/me', {
      method: 'PATCH',
      headers: { 'content-type': 'application/json', authorization: `Bearer ${stale}` },
      body: JSON.stringify({ showcase_title: 'ghost' }),
    });
    expect(patched.status).toBe(401);
  });

  it('frees the email and the pseudo for a new account', async () => {
    expect((await remove({ password: PASSWORD })).status).toBe(204);
    const again = await register(EMAIL, PSEUDO);
    expect(again.user.id).not.toBe(userId);
  });

  it('deletes nobody else', async () => {
    expect((await remove({ password: PASSWORD })).status).toBe(204);
    expect((await login(OTHER_EMAIL, PASSWORD)).status).toBe(200);
  });

  it('needs a token', async () => {
    const res = await app.request('/me', {
      method: 'DELETE',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ password: PASSWORD }),
    });
    expect(res.status).toBe(401);
    await expect(stored()).resolves.toBeDefined();
  });
});
