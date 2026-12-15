import type { CollectionItem } from '../schemas/catalogue.js';
import type { Executor } from '../packs/cards.js';
import { COLUMNS, TAGS, type HamsterFilters, hamsterFilterClauses, toHamster } from './hamsters.js';

/**
 * The player's inventory (6.3). The endpoint that makes duplicates visible —
 * with no currency and no recycling, being seen is their only role in the game.
 * It also feeds the showcase editor (EPIC-7), which may only offer owned cards.
 */

export type CollectionSort = 'name' | 'rarity' | 'obtained';

export type CollectionResult = {
  items: CollectionItem[];
  /** DISTINCT cards owned, never the sum of the amounts. */
  total_owned: number;
  /** The catalogue's size, read from the table. */
  total_cards: number;
};

/**
 * `userId` comes from the verified JWT and from nowhere else. A `?user_id=`
 * parameter here would hand every player's collection to anyone who guesses a
 * UUID.
 *
 * No pagination: a collection is bounded by the catalogue (280 rows at most),
 * unlike `GET /hamsters` which is open-ended. The client still reads
 * `total_owned` rather than counting `items`, so adding pagination later costs
 * it nothing.
 */
export async function listCollection(
  exec: Executor,
  userId: string,
  filters: HamsterFilters,
  sort: CollectionSort,
): Promise<CollectionResult> {
  const clauses = hamsterFilterClauses(filters);

  let query = exec
    .selectFrom('collection')
    .innerJoin('hamsters', 'hamsters.id', 'collection.hamster_id')
    .select([
      ...COLUMNS.map((column) => `hamsters.${column}` as const),
      TAGS.as('tags'),
      'collection.amount',
      'collection.first_obtained_at',
    ])
    .where('collection.user_id', '=', userId)
    .where((eb) => eb.and(clauses));

  switch (sort) {
    case 'obtained':
      // Most recent first: after a draw, the player wants to see what they just
      // got, not the alphabet.
      query = query.orderBy('collection.first_obtained_at', 'desc');
      break;
    case 'rarity':
      /**
       * ASCENDING, and that is not a typo. The PostgreSQL enum is declared
       * `('legendary','ultra-rare','rare','common')` and an enum sorts by
       * DECLARATION order, so `ASC` puts legendary first. `DESC` would open the
       * list on the commons — the exact opposite of what the screen wants.
       * Verified against the live database.
       */
      query = query.orderBy('hamsters.rarity', 'asc');
      break;
    default:
      query = query.orderBy('hamsters.name');
  }

  // `id` last in every case: card names are not unique and two cards can share
  // a rarity or a timestamp, so without it the order of ties drifts between
  // two identical requests.
  const rows = await query.orderBy('hamsters.id').execute();

  const totals = await exec
    .selectFrom('collection')
    .select((eb) => eb.fn.countAll<string>().as('owned'))
    .where('user_id', '=', userId)
    .executeTakeFirstOrThrow();

  const cards = await exec
    .selectFrom('hamsters')
    .select((eb) => eb.fn.countAll<string>().as('total'))
    .executeTakeFirstOrThrow();

  return {
    items: rows.map((row) => ({
      hamster: toHamster(row),
      amount: row.amount,
      first_obtained_at: new Date(row.first_obtained_at as Date).toISOString(),
    })),
    /**
     * COUNT, not SUM(amount), and DELIBERATELY UNFILTERED.
     *
     * `total_owned` / `total_cards` is a progress indicator — "120 of 280" —
     * not a paging cursor, so it keeps its meaning while the list in front of
     * it is filtered; `items.length` is the filtered count. Confusing it with
     * `SUM(amount)` is what makes an app display "610 / 280": the two diverge
     * from the very first duplicate.
     */
    total_owned: Number(totals.owned),
    total_cards: Number(cards.total),
  };
}
