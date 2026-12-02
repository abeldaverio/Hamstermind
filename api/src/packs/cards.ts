import { type Kysely, type Transaction, sql } from 'kysely';
import type { DB, Rarity } from '../db-types.js';
import { drawRarities } from './draw.js';

/**
 * The database half of the draw (5.1): rarity -> an actual card.
 *
 * Split from `draw.ts` so the game rule stays testable without Postgres, and
 * so 5.3 can run the whole thing inside its transaction: every function here
 * takes the executor as a parameter and never reaches for the global `db`.
 */

/** `db` or a transaction — 5.3 passes its transaction, nothing else may. */
export type Executor = Kysely<DB> | Transaction<DB>;

export type DrawnCard = {
  hamster_id: string;
  /** The rarity that was rolled, which is also the card's own. */
  rarity: Rarity;
};

/**
 * One uniformly random card of the given rarity, chosen by `rng` rather than by
 * the database.
 *
 * `ORDER BY random() LIMIT 1` would be shorter, but it puts the randomness in
 * Postgres: a whole opening then becomes impossible to reproduce from a seed,
 * which is exactly what makes a bad draw impossible to debug. Here the ordering
 * by id is stable, `row_number()` indexes the rarity's pool, and the injected
 * `rng` picks the offset — so a seeded generator replays an entire booster,
 * card for card.
 *
 * One round trip and no cached count: `count(*) OVER ()` comes back from the
 * same scan. Caching the per-rarity totals at startup would be faster still and
 * would quietly break the moment `db-reset.sh` loads a CSV with a different
 * number of cards.
 */
export async function pickRandomByRarity(
  exec: Executor,
  rarity: Rarity,
  rng: () => number,
): Promise<string> {
  const roll = rng();

  const { rows } = await sql<{ id: string }>`
    with pool as (
      select "id",
             row_number() over (order by "id") - 1 as n,
             count(*) over () as total
        from "hamsters"
       where "rarity" = ${rarity}
    )
    -- The cast is not decoration: without it Postgres types the placeholder
    -- from the bigint it is multiplied by and rejects 0.42 as "invalid input
    -- syntax for type bigint".
    select "id" from pool where n = floor(${roll}::double precision * total)::bigint
  `.execute(exec);

  const id = rows[0]?.id;
  if (id === undefined) {
    // No card at all in that tier: the catalogue was seeded wrong or the
    // rarities were never derived. A player cannot cause this, so it is a 500
    // with a message that says what to fix, not a game error.
    throw new Error(`no hamster with rarity "${rarity}": the catalogue is incomplete`);
  }
  return id;
}

/**
 * A full booster: five cards, in reveal order.
 *
 * The same card CAN come up twice in one booster, and that is deliberate
 * (5.1). Standard gacha behaviour, no rejection loop to write, and no downside
 * here because duplicates are shown as "x7" — a repeat simply increments
 * `amount` by 2. Owned cards are not filtered out either: the game has no
 * mercy rule, and a player at 100 % completion must still be able to open one.
 */
export async function drawCards(exec: Executor, rng: () => number): Promise<DrawnCard[]> {
  const rarities = drawRarities(rng);

  // Sequential, not Promise.all: inside 5.3's transaction these share one
  // connection, and firing them in parallel on a single transaction is how you
  // get "another query is already in progress".
  const cards: DrawnCard[] = [];
  for (const rarity of rarities) {
    cards.push({ hamster_id: await pickRandomByRarity(exec, rarity, rng), rarity });
  }
  return cards;
}
