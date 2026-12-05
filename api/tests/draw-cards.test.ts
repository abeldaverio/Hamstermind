import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { db } from '../src/db.js';
import type { Rarity } from '../src/db-types.js';
import { drawCards, pickRandomByRarity } from '../src/packs/cards.js';

/**
 * The database half of the draw (5.1), against the real seeded catalogue.
 *
 * Read-only: nothing here inserts, so there is nothing to clean up. The one
 * test that needs a tier to be empty does its DELETE inside a transaction it
 * then rolls back, which is also the only way to reach that error path without
 * breaking the seed for every other suite.
 */

const RARITIES: Rarity[] = ['common', 'rare', 'ultra-rare', 'legendary'];
let counts: Record<string, number>;

beforeAll(async () => {
  const rows = await db
    .selectFrom('hamsters')
    .select(['rarity', (eb) => eb.fn.countAll<string>().as('n')])
    .groupBy('rarity')
    .execute();
  counts = Object.fromEntries(rows.map((r) => [String(r.rarity), Number(r.n)]));
});

afterAll(async () => {
  await db.destroy();
});

describe('pickRandomByRarity', () => {
  it('returns a card of exactly the rarity asked for', async () => {
    for (const rarity of RARITIES) {
      const id = await pickRandomByRarity(db, rarity, Math.random);
      const card = await db
        .selectFrom('hamsters')
        .select(['id', 'rarity'])
        .where('id', '=', id)
        .executeTakeFirstOrThrow();
      expect(card.rarity, rarity).toBe(rarity);
    }
  });

  it('is driven by the injected rng, not by the database', async () => {
    // Same roll, same card — `ORDER BY random()` could not promise this, and
    // without it a reported bad draw cannot be replayed.
    const a = await pickRandomByRarity(db, 'legendary', () => 0.5);
    const b = await pickRandomByRarity(db, 'legendary', () => 0.5);
    expect(a).toBe(b);

    const first = await pickRandomByRarity(db, 'legendary', () => 0);
    expect(first).not.toBe(await pickRandomByRarity(db, 'legendary', () => 0.99));
  });

  it('can reach every card of a tier, not a subset', async () => {
    // Sweeping the whole of [0, 1) must enumerate the pool exactly: an
    // off-by-one in the offset makes one card unobtainable for good, and
    // nobody would ever notice on a 145-card tier.
    for (const rarity of ['legendary', 'ultra-rare'] as Rarity[]) {
      const total = counts[rarity]!;
      const seen = new Set<string>();
      for (let i = 0; i < total * 4; i++) {
        seen.add(await pickRandomByRarity(db, rarity, () => i / (total * 4)));
      }
      expect(seen.size, rarity).toBe(total);
    }
  });

  it('says what is wrong when a tier holds no card at all', async () => {
    const sentinel = new Error('rollback');
    await expect(
      db.transaction().execute(async (trx) => {
        // showcase_slot and pack_opening_card reference hamsters with NO
        // ACTION, so the delete below is BLOCKED by any account that
        // showcases a legendary or has ever drawn one: the demo account of
        // 8.1 does, and so does any teammate who has played locally. Clearing
        // them first, inside this same transaction, keeps this test about an
        // empty tier instead of about whoever used the database last. All of
        // it is rolled back by the sentinel.
        // Listed once as plain ids rather than as a shared subquery builder:
        // one typed Kysely helper cannot span two different delete builders.
        const legendary = await trx
          .selectFrom('hamsters')
          .select('id')
          .where('rarity', '=', 'legendary')
          .execute();
        const legendaryIds = legendary.map((h) => h.id);
        await trx.deleteFrom('showcase_slot').where('hamster_id', 'in', legendaryIds).execute();
        await trx
          .deleteFrom('pack_opening_card')
          .where('hamster_id', 'in', legendaryIds)
          .execute();
        await trx.deleteFrom('hamsters').where('rarity', '=', 'legendary').execute();
        await expect(pickRandomByRarity(trx, 'legendary', Math.random)).rejects.toThrow(
          /no hamster with rarity "legendary"/,
        );
        // Always roll back: the seed must survive this suite.
        throw sentinel;
      }),
    ).rejects.toBe(sentinel);

    expect(
      await db
        .selectFrom('hamsters')
        .select((eb) => eb.fn.countAll<string>().as('n'))
        .where('rarity', '=', 'legendary')
        .executeTakeFirstOrThrow(),
    ).toEqual({ n: String(counts.legendary) });
  });
});

describe('drawCards', () => {
  it('draws five real cards whose rarities match the rolled ones', async () => {
    const cards = await drawCards(db, Math.random);
    expect(cards).toHaveLength(5);

    const rows = await db
      .selectFrom('hamsters')
      .select(['id', 'rarity'])
      .where(
        'id',
        'in',
        cards.map((c) => c.hamster_id),
      )
      .execute();
    const actual = new Map(rows.map((r) => [r.id, r.rarity]));
    for (const card of cards) {
      expect(actual.get(card.hamster_id), card.hamster_id).toBe(card.rarity);
    }
  });

  it('never closes a booster on a common', async () => {
    for (let i = 0; i < 50; i++) {
      const cards = await drawCards(db, Math.random);
      expect(cards[4]!.rarity).not.toBe('common');
    }
  });

  it('lets the same card come up twice in one booster, deliberately', async () => {
    // rng = 0 forces four commons and the first card of each pool, so the
    // duplicate is certain rather than hoped for. No error, no rejection loop,
    // no de-duplication: 5.3 will simply add 2 to `amount`.
    const cards = await drawCards(db, () => 0);
    const ids = cards.map((c) => c.hamster_id);
    expect(new Set(ids).size).toBeLessThan(ids.length);
    expect(cards.slice(0, 4).map((c) => c.rarity)).toEqual(['common', 'common', 'common', 'common']);
    expect(new Set(ids.slice(0, 4)).size).toBe(1);
  });

  it('works inside a transaction, which is how 5.3 will call it', async () => {
    const cards = await db.transaction().execute((trx) => drawCards(trx, Math.random));
    expect(cards).toHaveLength(5);
  });
});
