import { randomUUID } from 'node:crypto';
import { type Transaction, sql } from 'kysely';
import { loadHamstersByIds } from '../catalogue/hamsters.js';
import { db } from '../db.js';
import type { DB } from '../db-types.js';
import { apiError } from '../errors.js';
import type { PackOpening } from '../schemas/catalogue.js';
import { computeAccrual } from './accrual.js';
import { type DrawnCard, drawCards } from './cards.js';

/**
 * Opening a booster (5.3) — the most critical endpoint of the backend.
 *
 * Five effects that must stand or fall together: accrue the credits, spend one,
 * draw five cards, upsert the collection, write the history. Written naively,
 * a double-tap on the button opens two boosters with one credit, and it is
 * reproducible by hand at the defence.
 */

/** What the transaction settles, before the cards are fleshed out for the response. */
type Opened = {
  pack_opening_id: string;
  opened_at: Date;
  cards: { hamster_id: string; was_new: boolean }[];
  pack_credit_left: number;
  next_pack_in_seconds: number;
};

/**
 * `rng` is a parameter for the tests only: a generator that throws injects a
 * fault halfway through the transaction, which is how "the rollback really
 * rolls back" gets proven, and a seeded one makes a whole opening replayable.
 * Production passes nothing.
 */
export async function openPack(
  userId: string,
  rng: () => number = Math.random,
): Promise<PackOpening> {
  const opened = await db.transaction().execute<Opened>(async (trx) => {
    /**
     * THE ROW LOCK IS THE INDISPENSABLE PIECE.
     *
     * Two concurrent openings both read `pack_credit = 1`, both write 0, and
     * the player gets 10 cards for one credit. Under READ COMMITTED — the
     * PostgreSQL default — there is no serialisation error at all: both
     * requests simply succeed. `forUpdate()` makes the second transaction wait
     * for the first one's COMMIT, re-read 0, and answer 409.
     *
     * A conditional `UPDATE ... WHERE pack_credit > 0` would protect the
     * decrement alone; the accrual also has to read `last_accrual_at` and write
     * it back consistently in the same step. The lock covers both.
     */
    const user = await trx
      .selectFrom('user')
      .select(['pack_credit', 'last_accrual_at'])
      .where('id', '=', userId)
      .forUpdate()
      .executeTakeFirst();

    // Same 401 as every other authenticated endpoint: the token is still
    // validly signed, the account behind it is gone.
    if (user === undefined) throw apiError('INVALID_CREDENTIALS');

    // One `now` for the whole transaction. Calling `new Date()` again later
    // would make the timer disagree with the credit by the duration of the
    // transaction itself.
    const now = new Date();
    const accrual = computeAccrual(user.pack_credit, new Date(user.last_accrual_at as Date), now);

    // Rolls back and releases the lock. Nothing has been written yet anyway,
    // but the next query would be the UPDATE.
    if (accrual.pack_credit < 1) throw apiError('NO_PACK_AVAILABLE');

    const packCreditLeft = accrual.pack_credit - 1;

    // Both columns, together: the credits actually owned AND the anchor the
    // accrual advanced to. Writing only the first would re-grant, on the next
    // request, every credit this one just banked.
    await trx
      .updateTable('user')
      .set({ pack_credit: packCreditLeft, last_accrual_at: accrual.last_accrual_at })
      .where('id', '=', userId)
      .execute();

    const drawn = await drawCards(trx, rng);

    // The history row comes before its cards: `pack_opening_card` references
    // it. `id` is supplied here because the column has no DEFAULT, while
    // `opened_at` takes its own and comes back via RETURNING — recomputing a
    // date on the Node side would put a different value in the response than
    // in the table.
    const opening = await trx
      .insertInto('pack_opening')
      .values({ id: randomUUID(), user_id: userId })
      .returning(['id', 'opened_at'])
      .executeTakeFirstOrThrow();

    const cards = await creditCollection(trx, userId, drawn);

    // One multi-row INSERT, in draw order.
    await trx
      .insertInto('pack_opening_card')
      .values(
        cards.map((card) => ({
          pack_opening_id: opening.id,
          hamster_id: card.hamster_id,
          was_new: card.was_new,
        })),
      )
      .execute();

    /**
     * Recomputed AFTER the decrement, and this is not cosmetic: at the cap the
     * timer is frozen at 0, and a balance dropping from 10 to 9 restarts it.
     * Reusing `accrual.next_pack_in_seconds` here would tell the player 0
     * seconds forever.
     */
    const after = computeAccrual(packCreditLeft, accrual.last_accrual_at, now);

    return {
      pack_opening_id: opening.id,
      opened_at: opening.opened_at as Date,
      cards,
      pack_credit_left: packCreditLeft,
      next_pack_in_seconds: after.next_pack_in_seconds,
    };
  });

  /**
   * Outside the transaction on purpose. The row lock is held for the whole of
   * it and serialises this player's openings, so the read that only shapes the
   * response — five cards with their descriptions — has no business under it.
   */
  const hamsters = await loadHamstersByIds(db, opened.cards.map((card) => card.hamster_id));

  return {
    pack_opening_id: opened.pack_opening_id,
    opened_at: opened.opened_at.toISOString(),
    cards: opened.cards.map((card) => {
      const hamster = hamsters.get(card.hamster_id);
      if (hamster === undefined) {
        // Only reachable if a card was deleted between the draw and this read.
        throw new Error(`hamster ${card.hamster_id} vanished between the draw and the response`);
      }
      return { hamster, was_new: card.was_new };
    }),
    pack_credit_left: opened.pack_credit_left,
    next_pack_in_seconds: opened.next_pack_in_seconds,
  };
}

/**
 * Adds the drawn cards to the collection, one upsert each, and reports which
 * ones were new.
 *
 * `was_new` comes from `RETURNING amount`, never from a prior "do I own this?"
 * SELECT: when the same card is drawn twice in one booster, that SELECT answers
 * "new" both times. The upsert cannot — the second one sees the first's
 * uncommitted row, bumps `amount` to 2, and reports it.
 *
 * Sequential for the same reason as the draw: one connection per transaction,
 * and parallel queries on it fail with "another query is already in progress".
 */
async function creditCollection(
  trx: Transaction<DB>,
  userId: string,
  drawn: readonly DrawnCard[],
): Promise<{ hamster_id: string; was_new: boolean }[]> {
  const cards: { hamster_id: string; was_new: boolean }[] = [];

  for (const card of drawn) {
    const row = await trx
      .insertInto('collection')
      .values({ user_id: userId, hamster_id: card.hamster_id, amount: 1 })
      .onConflict((oc) =>
        oc.columns(['user_id', 'hamster_id']).doUpdateSet({
          // `collection.amount`, not `excluded.amount`: the stored count plus
          // one. And `first_obtained_at` is deliberately absent — touching it
          // here would reset the date the player first got the card on every
          // duplicate.
          amount: sql<number>`"collection"."amount" + 1`,
        }),
      )
      .returning('amount')
      .executeTakeFirstOrThrow();

    cards.push({ hamster_id: card.hamster_id, was_new: row.amount === 1 });
  }

  return cards;
}
