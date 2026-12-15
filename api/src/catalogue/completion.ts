import type { Executor } from '../packs/cards.js';
import type { Completion } from '../schemas/user.js';

/**
 * Completion over the catalogue (6.4) — the game's main progression indicator.
 * With no currency and no trading, completion and the showcase are the only two
 * long-term goals, so this number is the one players watch.
 *
 * Shared, not duplicated: `GET /me` returns the whole object and
 * `GET /users/{pseudo}` (7.3) keeps only `.percent` from it. Two
 * implementations would eventually disagree, and the player would see one
 * percentage on their profile and another on their public page.
 */

/**
 * The four rarities, in display order, as the single starting point for
 * `by_rarity`.
 *
 * Building that object from the query's rows instead would omit every rarity
 * the player owns nothing of — a brand-new account would come back with an
 * empty object, and C's non-nullable Kotlin fields would fail to deserialise.
 * The keys come from this list; the counts are joined onto it.
 */
const RARITIES = ['common', 'rare', 'ultra-rare', 'legendary'] as const;

/** `count(*)` is a bigint, which `pg` hands back as a string to avoid losing precision. */
const count = (value: unknown): number => Number(value ?? 0);

/**
 * One decimal place, as a number.
 *
 * `toFixed(1)` returns a STRING and breaks the schema's `number` type, which
 * then reaches Kotlin as a quoted value. And `120 / 280 * 100` is
 * 42.857142857142854 raw, which is not what a progress bar should print.
 */
export const percent1 = (owned: number, total: number): number =>
  total === 0 ? 0 : Math.round((owned / total) * 1000) / 10;

/**
 * ONE query, not one per rarity.
 *
 * The totals come from the database on every call, never from a constant:
 * 140/84/42/14 are today's figures, written by `build_dataset.py` at the
 * 50/30/15/5 % split of issue 1.2, and `scrapping/app.py` can delete cards in
 * bulk. Hard-coding them guarantees a wrong percentage from the first deletion
 * onwards.
 */
export async function getCompletion(exec: Executor, userId: string): Promise<Completion> {
  const rows = await exec
    .selectFrom('hamsters')
    // LEFT JOIN with the user id IN the join condition, not in a WHERE: a WHERE
    // would drop every card the player does not own, and with it the totals
    // this is supposed to compute.
    .leftJoin('collection', (join) =>
      join
        .onRef('collection.hamster_id', '=', 'hamsters.id')
        .on('collection.user_id', '=', userId),
    )
    .select((eb) => [
      'hamsters.rarity',
      eb.fn.countAll<string>().as('total'),
      // DISTINCT and over hamster_id, never SUM(collection.amount): a player
      // with duplicates would otherwise come out at "138 % completion".
      eb.fn.count<string>('collection.hamster_id').distinct().as('owned'),
    ])
    // A card with no rarity cannot be drawn by the weighted engine (5.1), so
    // counting it would put part of the catalogue permanently out of reach and
    // make 100 % unattainable. It also preserves what the contract promises:
    // the four tier totals add up to `total`.
    .where('hamsters.rarity', 'is not', null)
    .groupBy('hamsters.rarity')
    .execute();

  const by_rarity = Object.fromEntries(
    RARITIES.map((rarity) => {
      const row = rows.find((r) => r.rarity === rarity);
      // COALESCE on the JS side: a rarity nobody owns any card of still has to
      // appear, with owned 0 rather than null.
      return [rarity, { owned: count(row?.owned), total: count(row?.total) }];
    }),
  ) as Completion['by_rarity'];

  // Summed from the tiers rather than counted again, so the parts cannot
  // disagree with the whole whatever the query returned.
  const tiers = Object.values(by_rarity);
  const owned = tiers.reduce((n, t) => n + t.owned, 0);
  const total = tiers.reduce((n, t) => n + t.total, 0);

  return { owned, total, percent: percent1(owned, total), by_rarity };
}
