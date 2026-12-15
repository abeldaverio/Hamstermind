import { randomUUID } from 'node:crypto';
import { Kysely, PostgresDialect } from 'kysely';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { getCompletion, percent1 } from '../src/catalogue/completion.js';
import { db, pool } from '../src/db.js';
import type { DB, Rarity } from '../src/db-types.js';
import { CompletionSchema } from '../src/schemas/user.js';

/**
 * Completion (6.4), against the real catalogue. The shape is consumed by C for
 * the progress UI and by `GET /users/{pseudo}` (7.3), which keeps only
 * `percent`.
 */
const EMAIL_PREFIX = 'compl-test-';
const PSEUDO_PREFIX = 'compltest';
/** The extra card the "totals are not hardcoded" test inserts. */
const CARD_NAME = 'compl-test-card';

const app = createApp({ mock: false });

let userId = '';
let byRarity: Record<Rarity, string>;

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
  await db.deleteFrom('hamsters').where('name', '=', CARD_NAME).execute();
}

beforeAll(async () => {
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
  const res = await app.request('/auth/register', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({
      email: `${EMAIL_PREFIX}ok@example.test`,
      pseudo: `${PSEUDO_PREFIX}-ok`,
      password: 'password1',
    }),
  });
  expect(res.status).toBe(201);
  userId = ((await res.json()) as { user: { id: string } }).user.id;
});

afterAll(async () => {
  await wipe();
  await db.destroy();
});

const give = (cards: { hamster_id: string; amount: number }[]) =>
  db
    .insertInto('collection')
    .values(cards.map((card) => ({ user_id: userId, ...card })))
    .execute();

describe('getCompletion', () => {
  it('reports the real catalogue, not the figures in the ticket', async () => {
    const completion = CompletionSchema.parse(await getCompletion(db, userId));

    // The ticket says 288 and 145/86/43/14. The catalogue holds 280 cards —
    // 288 is the number of Instagram posts, 8 were rejected by hand — and the
    // rarity split is 140/84/42/14, the exact 50/30/15/5 % of issue 1.2 that
    // `build_dataset.py --recompute-rarity` now writes.
    expect(completion.total).toBe(280);
    expect(completion.by_rarity.common.total).toBe(140);
    expect(completion.by_rarity.rare.total).toBe(84);
    expect(completion.by_rarity['ultra-rare'].total).toBe(42);
    expect(completion.by_rarity.legendary.total).toBe(14);
  });

  it('gives a fresh account four keys at zero, never an empty object', async () => {
    const completion = CompletionSchema.parse(await getCompletion(db, userId));
    expect(completion.owned).toBe(0);
    expect(completion.percent).toBe(0);
    // The LEFT JOIN produces NULLs for a player with no cards; coming back as
    // `null` would fail C's non-nullable Kotlin fields.
    expect(Object.keys(completion.by_rarity).sort()).toEqual(
      ['common', 'legendary', 'rare', 'ultra-rare'].sort(),
    );
    expect(Object.values(completion.by_rarity).every((t) => t.owned === 0)).toBe(true);
  });

  it('counts a card owned 7 times once — COUNT DISTINCT, not SUM(amount)', async () => {
    await give([{ hamster_id: byRarity.legendary, amount: 7 }]);

    const completion = await getCompletion(db, userId);
    expect(completion.owned).toBe(1);
    expect(completion.by_rarity.legendary.owned).toBe(1);
    // SUM(amount) here would be 7 against a total of 14, i.e. "50 %" of the
    // legendary tier owned on the strength of a single card.
    expect(completion.by_rarity.legendary.total).toBe(14);
  });

  it('keeps the parts equal to the whole', async () => {
    await give(
      Object.values(byRarity).map((id) => ({ hamster_id: id, amount: 1 })),
    );

    const completion = await getCompletion(db, userId);
    const tiers = Object.values(completion.by_rarity);
    expect(tiers.reduce((n, t) => n + t.owned, 0)).toBe(completion.owned);
    expect(tiers.reduce((n, t) => n + t.total, 0)).toBe(completion.total);
    expect(completion.owned).toBe(4);
  });

  it('rounds percent to one decimal place, as a number', async () => {
    await give([{ hamster_id: byRarity.common, amount: 1 }]);

    const completion = await getCompletion(db, userId);
    // 1 / 280 = 0.3571...
    expect(completion.percent).toBe(0.4);
    expect(typeof completion.percent).toBe('number');
    // toFixed(1) would hand Kotlin a quoted "0.4".
    expect(String(completion.percent)).not.toContain('"');
  });

  it('reads the totals from the database: a 281st card moves them', async () => {
    // The extra card lives inside a transaction that is always rolled back.
    // Committing it, even for the few milliseconds it used to take to insert
    // and delete it again, makes every test running IN PARALLEL that counts
    // the catalogue fail at random — me.test.ts cross-checks completion.total
    // against `count(*) where rarity is not null` and saw 281 against 280.
    const before = await getCompletion(db, userId);
    const sentinel = new Error('rollback');

    await expect(
      db.transaction().execute(async (trx) => {
        await trx
          .insertInto('hamsters')
          .values({
            id: randomUUID(),
            name: CARD_NAME,
            description: 'inserted by the completion test',
            artist: '@almarts27',
            url: 'https://www.instagram.com/p/TEST/media/?size=l',
            source: 'https://www.instagram.com/p/TEST/',
            rarity: 'common',
          })
          .execute();

        const during = await getCompletion(trx, userId);
        expect(during.total).toBe(before.total + 1);
        expect(during.by_rarity.common.total).toBe(before.by_rarity.common.total + 1);
        throw sentinel;
      }),
    ).rejects.toBe(sentinel);

    const after = await getCompletion(db, userId);
    expect(after).toEqual(before);
  });

  it('ignores a card with no rarity, so 100 % stays reachable', async () => {
    // Rolled back, for the same reason as the test above.
    const sentinel = new Error('rollback');

    await expect(
      db.transaction().execute(async (trx) => {
        await trx
          .insertInto('hamsters')
          .values({
            id: randomUUID(),
            name: CARD_NAME,
            description: 'no rarity: EPIC-1 has not derived it',
            artist: '@almarts27',
            url: 'https://www.instagram.com/p/TEST/media/?size=l',
            source: 'https://www.instagram.com/p/TEST/',
            rarity: null,
          })
          .execute();

        // The weighted draw selects BY rarity, so this card can never be
        // obtained. Counting it would cap the whole game below 100 %.
        const completion = await getCompletion(trx, userId);
        expect(completion.total).toBe(280);
        throw sentinel;
      }),
    ).rejects.toBe(sentinel);
  });

  it('does it in a single query, not one per rarity', async () => {
    /**
     * The acceptance criterion says "verifiable in the logs". Rather than read
     * logs by hand, this counts them: a second Kysely over the SAME pool, with
     * a log hook. `getCompletion` taking its executor as a parameter is what
     * makes this possible at all.
     *
     * Not destroyed here — it shares `pool`, which `db.destroy()` closes once.
     */
    const seen: string[] = [];
    const logged = new Kysely<DB>({
      dialect: new PostgresDialect({ pool }),
      log: (event) => {
        if (event.level === 'query') seen.push(event.query.sql);
      },
    });

    await getCompletion(logged, userId);

    expect(seen).toHaveLength(1);
    expect(seen[0]!.toLowerCase()).toContain('left join');
    expect(seen[0]!.toLowerCase()).toContain('group by');
  });

  it('is what GET /me serves', async () => {
    await give([{ hamster_id: byRarity.rare, amount: 2 }]);

    const token = ((await (
      await app.request('/auth/login', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({
          email: `${EMAIL_PREFIX}ok@example.test`,
          password: 'password1',
        }),
      })
    ).json()) as { token: string }).token;

    const body = (await (
      await app.request('/me', { headers: { authorization: `Bearer ${token}` } })
    ).json()) as { completion: unknown };

    // One implementation, so the profile and the public page can never show
    // two different percentages.
    expect(body.completion).toEqual(await getCompletion(db, userId));
  });
});

describe('percent1', () => {
  it('never divides by zero and never returns a string', () => {
    expect(percent1(0, 0)).toBe(0);
    expect(percent1(120, 280)).toBe(42.9);
    expect(percent1(280, 280)).toBe(100);
    expect(percent1(1, 3)).toBe(33.3);
  });
});
