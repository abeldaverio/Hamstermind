import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { db } from '../src/db.js';
import { openPack } from '../src/packs/open-pack.js';
import { PackOpeningSchema } from '../src/schemas/catalogue.js';

/**
 * The draw history (5.4). `pack_opening` and `pack_opening_card` exist to be
 * evidence when a player says "I got three legendaries in a row", and to make a
 * "recent draws" screen possible without touching the backend again. They are
 * filled by the same transaction as the opening itself (5.3), so what is tested
 * here is that the rows match the response and that nothing survives a
 * rollback.
 */
const EMAIL_PREFIX = 'hist-test-';
const PSEUDO_PREFIX = 'histtest';

const PASSWORD = 'password1';
const EMAIL = `${EMAIL_PREFIX}ok@example.test`;
const PSEUDO = `${PSEUDO_PREFIX}-ok`;

const app = createApp({ mock: false });

let userId = '';
let token = '';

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

async function freshAccount() {
  await wipe();
  const res = await app.request('/auth/register', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ email: EMAIL, pseudo: PSEUDO, password: PASSWORD }),
  });
  expect(res.status).toBe(201);
  const body = (await res.json()) as { token: string; user: { id: string } };
  userId = body.user.id;
  token = body.token;
}

const setCredit = (credit: number) =>
  db
    .updateTable('user')
    .set({ pack_credit: credit, last_accrual_at: new Date() })
    .where('id', '=', userId)
    .execute();

const openings = () =>
  db.selectFrom('pack_opening').selectAll().where('user_id', '=', userId).execute();

const historyCards = (packOpeningId: string) =>
  db
    .selectFrom('pack_opening_card')
    .selectAll()
    .where('pack_opening_id', '=', packOpeningId)
    .execute();

beforeAll(freshAccount);
beforeEach(freshAccount);

afterAll(async () => {
  await wipe();
  await db.destroy();
});

describe('the draw history', () => {
  it('writes exactly 1 opening and 5 cards, matching the response', async () => {
    const res = await app.request('/me/packs/open', {
      method: 'POST',
      headers: { authorization: `Bearer ${token}` },
    });
    const body = PackOpeningSchema.parse(await res.json());

    const rows = await openings();
    expect(rows).toHaveLength(1);
    expect(rows[0]!.id).toBe(body.pack_opening_id);

    // `opened_at` is RETURNING, not a `new Date()` on the Node side: the
    // response and the table must agree exactly, not to within a round trip.
    expect(new Date(rows[0]!.opened_at as Date).toISOString()).toBe(body.opened_at);

    const cards = await historyCards(body.pack_opening_id);
    expect(cards).toHaveLength(5);
    // Same multiset of ids as the response, duplicates included.
    expect(cards.map((c) => c.hamster_id).sort()).toEqual(
      body.cards.map((c) => c.hamster.id).sort(),
    );
  });

  it('keeps the same card twice in one opening — no primary key to trip over', async () => {
    // The table deliberately has NO primary key on (pack_opening_id,
    // hamster_id), because a booster can draw the same card twice. Adding the
    // "cleaner" key makes this insert fail at random in production.
    const body = await openPack(userId, () => 0);
    const cards = await historyCards(body.pack_opening_id);
    expect(cards).toHaveLength(5);
    expect(new Set(cards.map((c) => c.hamster_id)).size).toBeLessThan(5);
  });

  it('counts exactly as many was_new rows as the account owns distinct cards', async () => {
    await setCredit(5);
    for (let i = 0; i < 5; i++) {
      expect(
        (
          await app.request('/me/packs/open', {
            method: 'POST',
            headers: { authorization: `Bearer ${token}` },
          })
        ).status,
      ).toBe(200);
    }

    const [wasNew, owned] = await Promise.all([
      db
        .selectFrom('pack_opening_card')
        .innerJoin('pack_opening', 'pack_opening.id', 'pack_opening_card.pack_opening_id')
        .select((eb) => eb.fn.countAll<string>().as('n'))
        .where('pack_opening.user_id', '=', userId)
        .where('pack_opening_card.was_new', '=', true)
        .executeTakeFirstOrThrow(),
      db
        .selectFrom('collection')
        .select((eb) => eb.fn.countAll<string>().as('n'))
        .where('user_id', '=', userId)
        .executeTakeFirstOrThrow(),
    ]);

    // On a fresh account every card came from a booster, so the two must match
    // exactly. A drift means `was_new` is being computed before the upsert.
    expect(Number(wasNew.n)).toBe(Number(owned.n));
    expect(await openings()).toHaveLength(5);
  });

  it('leaves no orphan opening behind a 409', async () => {
    await setCredit(0);
    const res = await app.request('/me/packs/open', {
      method: 'POST',
      headers: { authorization: `Bearer ${token}` },
    });
    expect(res.status).toBe(409);
    expect(await openings()).toHaveLength(0);
  });

  it('disappears with the account, by cascade, in one statement', async () => {
    const body = await openPack(userId);
    expect(await historyCards(body.pack_opening_id)).toHaveLength(5);

    // `pack_opening` cascades from "user" and `pack_opening_card` from
    // `pack_opening` — two hops, no constraint error, nothing to delete by hand.
    await db.deleteFrom('user').where('id', '=', userId).execute();

    expect(await openings()).toHaveLength(0);
    expect(await historyCards(body.pack_opening_id)).toHaveLength(0);
  });
});
