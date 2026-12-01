import type { App } from '../app.js';
import { db } from '../db.js';
import { apiError } from '../errors.js';
import { computeAccrual } from '../packs/accrual.js';
import { getMeRoute } from '../routes/me.js';
import type { Completion } from '../schemas/user.js';

/**
 * The four rarities, in display order, as the single starting point for
 * `by_rarity`.
 *
 * Building that object from a `GROUP BY` over the OWNED cards would omit every
 * rarity the player owns nothing of — a brand-new account would come back with
 * an empty object, and C's non-nullable Kotlin fields would fail to
 * deserialise. The keys come from this list; the counts are joined onto it.
 */
const RARITIES = ['common', 'rare', 'ultra-rare', 'legendary'] as const;

/** `count(*)` is a bigint, which `pg` hands back as a string to avoid losing precision. */
const count = (value: unknown): number => Number(value ?? 0);

/** One decimal place. `120 / 280 * 100` is 42.857142857142854 otherwise. */
const percent1 = (owned: number, total: number): number =>
  total === 0 ? 0 : Math.round((owned / total) * 1000) / 10;

/**
 * Completion over the catalogue.
 *
 * Three queries rather than one join: EPIC-6 owns the real computation and will
 * optimise it (issue 6.4). What matters here is the SHAPE, which is frozen.
 *
 * `total` counts only cards that HAVE a rarity. A rarity-less card cannot be
 * drawn by the weighted engine of 5.1, so counting it would put part of the
 * catalogue permanently out of reach and 100% would be unattainable. It also
 * keeps the invariant the contract promises: the four `total` values add up to
 * `total`. Today all 280 cards have one, so the two counts are equal.
 */
async function completionFor(userId: string): Promise<Completion> {
  const catalogue = await db
    .selectFrom('hamsters')
    .select((eb) => ['rarity', eb.fn.countAll().as('n')])
    .where('rarity', 'is not', null)
    .groupBy('rarity')
    .execute();

  const owned = await db
    .selectFrom('collection')
    .innerJoin('hamsters', 'hamsters.id', 'collection.hamster_id')
    .select((eb) => ['hamsters.rarity', eb.fn.countAll().as('n')])
    .where('collection.user_id', '=', userId)
    .where('hamsters.rarity', 'is not', null)
    .groupBy('hamsters.rarity')
    .execute();

  const by_rarity = Object.fromEntries(
    RARITIES.map((rarity) => [
      rarity,
      {
        owned: count(owned.find((r) => r.rarity === rarity)?.n),
        total: count(catalogue.find((r) => r.rarity === rarity)?.n),
      },
    ]),
  ) as Completion['by_rarity'];

  // Summed from the tiers rather than counted again, so the parts cannot
  // disagree with the whole no matter what the queries returned.
  const tiers = Object.values(by_rarity);
  const ownedTotal = tiers.reduce((n, t) => n + t.owned, 0);
  const total = tiers.reduce((n, t) => n + t.total, 0);

  return { owned: ownedTotal, total, percent: percent1(ownedTotal, total), by_rarity };
}

export function mountMeHandlers(app: App): void {
  app.openapi(getMeRoute, async (c) => {
    const { id } = c.get('user');

    const row = await db
      .selectFrom('user')
      .select(['id', 'pseudo', 'email', 'pack_credit', 'last_accrual_at', 'showcase_title'])
      .where('id', '=', id)
      .executeTakeFirst();

    // The token is validly signed but points at nobody: the account was deleted
    // through DELETE /me while the token was still in the app's storage. 401 is
    // what the contract promises here, and it is what makes B's 4.8 launch check
    // ("is my stored token still good?") work — a 404 would read as a routing
    // bug instead of "log in again".
    if (row === undefined) throw apiError('INVALID_CREDENTIALS', 'Invalid or expired token.');

    /**
     * READ-ONLY, deliberately.
     *
     * Persisting the accrued credits here is tempting and wrong: it puts a
     * second writer on `pack_credit` and `last_accrual_at`, one without the row
     * lock of 5.3, and a GET racing an opening is how a credit gets lost or
     * spent twice. Only POST /me/packs/open writes them.
     */
    const accrual = computeAccrual(row.pack_credit, new Date(row.last_accrual_at as Date));

    return c.json(
      {
        id: row.id,
        pseudo: row.pseudo,
        email: row.email,
        pack_credit: accrual.pack_credit,
        next_pack_in_seconds: accrual.next_pack_in_seconds,
        // null, never '': the column is nullable and C branches on null to
        // decide whether to show the title row at all.
        showcase_title: row.showcase_title,
        completion: await completionFor(id),
      },
      200,
    );
  });
}
