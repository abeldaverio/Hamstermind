import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { db } from '../src/db.js';
import type { Rarity } from '../src/db-types.js';
import { CollectionSchema } from '../src/schemas/catalogue.js';

/**
 * `GET /me/collection` (6.3) against the real catalogue.
 *
 * Two accounts throughout: the isolation assertion — A's token never returning
 * one of B's cards — is the one failure here that would be a data leak rather
 * than a bug.
 */
const EMAIL_PREFIX = 'coll-test-';
const PSEUDO_PREFIX = 'colltest';

const app = createApp({ mock: false });

type Account = { id: string; token: string };
let a: Account;
let b: Account;
let totalCards = 0;

/** One card per rarity, so the sort assertions have something to sort. */
let byRarity: Record<Rarity, string>;

const collection = (token: string, query = '') =>
  app.request(`/me/collection${query}`, { headers: { authorization: `Bearer ${token}` } });

const parsed = async (token: string, query = '') =>
  CollectionSchema.parse(await (await collection(token, query)).json());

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

async function register(name: string): Promise<Account> {
  const res = await app.request('/auth/register', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({
      email: `${EMAIL_PREFIX}${name}@example.test`,
      pseudo: `${PSEUDO_PREFIX}-${name}`,
      password: 'password1',
    }),
  });
  expect(res.status).toBe(201);
  const body = (await res.json()) as { token: string; user: { id: string } };
  return { id: body.user.id, token: body.token };
}

/** Grants cards directly: the draw is random, these tests need known rows. */
const give = (
  userId: string,
  cards: { hamster_id: string; amount: number; first_obtained_at: Date }[],
) =>
  db
    .insertInto('collection')
    .values(cards.map((card) => ({ user_id: userId, ...card })))
    .execute();

beforeAll(async () => {
  const counts = await db
    .selectFrom('hamsters')
    .select((eb) => eb.fn.countAll<string>().as('n'))
    .executeTakeFirstOrThrow();
  totalCards = Number(counts.n);

  const rarities: Rarity[] = ['common', 'rare', 'ultra-rare', 'legendary'];
  const picked = await Promise.all(
    rarities.map(async (rarity) => {
      const row = await db
        .selectFrom('hamsters')
        .select('id')
        .where('rarity', '=', rarity)
        .orderBy('id')
        .limit(1)
        .executeTakeFirstOrThrow();
      return [rarity, row.id] as const;
    }),
  );
  byRarity = Object.fromEntries(picked) as Record<Rarity, string>;
});

beforeEach(async () => {
  await wipe();
  [a, b] = await Promise.all([register('a'), register('b')]);
});

afterAll(async () => {
  await wipe();
  await db.destroy();
});

describe('GET /me/collection', () => {
  it('is empty on a fresh account but still reports the catalogue size', async () => {
    const body = await parsed(a.token);
    expect(body.items).toEqual([]);
    expect(body.total_owned).toBe(0);
    // 280, read from the table. The ticket text says 288, which is the number
    // of Instagram posts; 8 were rejected by hand.
    expect(body.total_cards).toBe(totalCards);
    expect(totalCards).toBe(280);
  });

  it('shows what a booster gave, between 1 and 5 lines', async () => {
    const opened = await app.request('/me/packs/open', {
      method: 'POST',
      headers: { authorization: `Bearer ${a.token}` },
    });
    expect(opened.status).toBe(200);

    const body = await parsed(a.token);
    expect(body.items.length).toBeGreaterThanOrEqual(1);
    // Fewer than 5 lines when the booster drew the same card twice, which it
    // legitimately can.
    expect(body.items.length).toBeLessThanOrEqual(5);
    expect(body.total_owned).toBe(body.items.length);

    const copies = body.items.reduce((sum, item) => sum + item.amount, 0);
    expect(copies).toBe(5);
  });

  it('collapses 7 copies into one line with amount 7', async () => {
    await give(a.id, [
      { hamster_id: byRarity.common, amount: 7, first_obtained_at: new Date() },
    ]);

    const body = await parsed(a.token);
    expect(body.items).toHaveLength(1);
    expect(body.items[0]!.amount).toBe(7);

    /**
     * total_owned is a COUNT, not a SUM(amount). The two diverge from the very
     * first duplicate, and confusing them is what makes an app display
     * "612 / 280".
     */
    expect(body.total_owned).toBe(1);
    expect(body.items.reduce((n, i) => n + i.amount, 0)).toBe(7);
  });

  it('sorts by name by default, with a stable tie-break', async () => {
    await give(
      a.id,
      Object.values(byRarity).map((id) => ({
        hamster_id: id,
        amount: 1,
        first_obtained_at: new Date(),
      })),
    );

    const names = (await parsed(a.token)).items.map((i) => i.hamster.name);
    expect([...names].sort((x, y) => (x < y ? -1 : x > y ? 1 : 0))).toEqual(names);
    expect((await parsed(a.token)).items.map((i) => i.hamster.id)).toEqual(
      (await parsed(a.token)).items.map((i) => i.hamster.id),
    );
  });

  it('sorts by rarity with the legendary first, not last', async () => {
    await give(
      a.id,
      Object.values(byRarity).map((id) => ({
        hamster_id: id,
        amount: 1,
        first_obtained_at: new Date(),
      })),
    );

    // The trap: the PostgreSQL enum is declared legendary -> common, so the
    // order is ASC. A DESC here would open the screen on the commons.
    const order = (await parsed(a.token, '?sort=rarity')).items.map((i) => i.hamster.rarity);
    expect(order).toEqual(['legendary', 'ultra-rare', 'rare', 'common']);
  });

  it('sorts by obtained date, newest first', async () => {
    const base = new Date('2026-11-01T00:00:00Z').getTime();
    await give(a.id, [
      { hamster_id: byRarity.common, amount: 1, first_obtained_at: new Date(base) },
      { hamster_id: byRarity.rare, amount: 1, first_obtained_at: new Date(base + 60_000) },
      { hamster_id: byRarity.legendary, amount: 1, first_obtained_at: new Date(base + 120_000) },
    ]);

    // Newest first: after a draw the player wants to see what they just got.
    const body = await parsed(a.token, '?sort=obtained');
    expect(body.items.map((i) => i.hamster.id)).toEqual([
      byRarity.legendary,
      byRarity.rare,
      byRarity.common,
    ]);
    expect(body.items[0]!.first_obtained_at).toBe('2026-11-01T00:02:00.000Z');
  });

  it('filters the list but keeps total_owned as the progress indicator', async () => {
    await give(
      a.id,
      Object.values(byRarity).map((id) => ({
        hamster_id: id,
        amount: 1,
        first_obtained_at: new Date(),
      })),
    );

    const body = await parsed(a.token, '?rarity=legendary');
    expect(body.items).toHaveLength(1);
    expect(body.items[0]!.hamster.rarity).toBe('legendary');

    /**
     * DELIBERATE, and the opposite of `GET /hamsters`: there `total` drives the
     * pagination, so it must follow the filter. Here `total_owned / total_cards`
     * is a progress pair — "4 of 280" — which would read as "1 of 280" if it
     * followed the filter, next to an unfiltered `total_cards`. The filtered
     * count is `items.length`.
     */
    expect(body.total_owned).toBe(4);
    expect(body.total_cards).toBe(totalCards);
  });

  it('rejects an unknown sort value', async () => {
    const res = await collection(a.token, '?sort=zzz');
    expect(res.status).toBe(422);
    expect(await res.json()).toMatchObject({ code: 'VALIDATION_ERROR' });
  });

  it("never shows one player the other account's cards", async () => {
    await give(b.id, [
      { hamster_id: byRarity.legendary, amount: 3, first_obtained_at: new Date() },
    ]);
    await give(a.id, [{ hamster_id: byRarity.common, amount: 1, first_obtained_at: new Date() }]);

    // The user id comes from the verified token and from nowhere else.
    const mine = await parsed(a.token);
    expect(mine.items.map((i) => i.hamster.id)).toEqual([byRarity.common]);
    expect(mine.total_owned).toBe(1);

    const theirs = await parsed(b.token);
    expect(theirs.items.map((i) => i.hamster.id)).toEqual([byRarity.legendary]);
    expect(theirs.items[0]!.amount).toBe(3);
  });

  it('needs a token', async () => {
    expect((await app.request('/me/collection')).status).toBe(401);
  });

  it('dates in ISO 8601 UTC', async () => {
    await give(a.id, [
      {
        hamster_id: byRarity.common,
        amount: 1,
        first_obtained_at: new Date('2026-11-26T08:00:00Z'),
      },
    ]);
    expect((await parsed(a.token)).items[0]!.first_obtained_at).toBe('2026-11-26T08:00:00.000Z');
  });
});
