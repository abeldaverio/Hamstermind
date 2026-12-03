import { db } from '../db.js';
import { apiError } from '../errors.js';
import type { Executor } from '../packs/cards.js';
import { COLUMNS, TAGS, toHamster } from '../catalogue/hamsters.js';
import type { Showcase, ShowcaseSlotInput } from '../schemas/showcase.js';
import { computeShowcaseScore } from './score.js';

/**
 * The showcase (7.1, 7.8) — the player's nine chosen cards.
 *
 * There is no `showcase` table: one showcase per player, so
 * `showcase_slot(user_id, position, hamster_id)` with its `(user_id, position)`
 * primary key is enough, and the title lives on `user.showcase_title`.
 */

/**
 * The showcase as the API returns it, read in one place.
 *
 * Shared with `GET /users/{pseudo}` (7.3): the public page and the owner's own
 * view must show the same slots and the same score, and two queries would drift.
 */
export async function loadShowcase(exec: Executor, userId: string): Promise<Showcase> {
  const rows = await exec
    .selectFrom('showcase_slot')
    .innerJoin('hamsters', 'hamsters.id', 'showcase_slot.hamster_id')
    .select([...COLUMNS.map((column) => `hamsters.${column}` as const), TAGS.as('tags'), 'showcase_slot.position'])
    // Ascending position, as the contract promises: C lays the 3x3 grid out in
    // array order rather than indexing by position.
    .orderBy('showcase_slot.position')
    .where('showcase_slot.user_id', '=', userId)
    .execute();

  const owner = await exec
    .selectFrom('user')
    .select('showcase_title')
    .where('id', '=', userId)
    .executeTakeFirst();

  const slots = rows.map((row) => ({ position: row.position, hamster: toHamster(row) }));

  return {
    title: owner?.showcase_title ?? null,
    slots,
    // The one score function (7.2), over the cards actually on display.
    score: computeShowcaseScore(slots.map((slot) => slot.hamster.rarity)),
  };
}

/**
 * Replaces the whole showcase: what the client sends IS the showcase
 * afterwards, and a position absent from the array becomes empty.
 *
 * That makes the endpoint idempotent and testable in one request, and it
 * relieves the app of computing diffs or holding an intermediate state.
 */
export async function replaceShowcase(
  userId: string,
  body: { title?: string | null | undefined; slots: ShowcaseSlotInput[] },
): Promise<Showcase> {
  const { slots } = body;

  /**
   * EVERY check happens BEFORE the transaction writes anything.
   *
   * Detecting a problem halfway through the inserts would mean the DELETE has
   * already run; the rollback saves the data, but only if the throw really
   * happens inside the transaction. Validating up front removes the question.
   */
  const positions = new Set(slots.map((slot) => slot.position));
  if (positions.size !== slots.length) throw apiError('DUPLICATE_POSITION');

  // The database says the same thing (constraint `showcase_slot_unique_card`),
  // and letting it answer would be a 500 instead of a 422. The rule exists
  // because the best showcase under the score of 7.2 would otherwise be nine
  // copies of your best legendary.
  const cards = new Set(slots.map((slot) => slot.hamster_id));
  if (cards.size !== slots.length) throw apiError('DUPLICATE_CARD');

  if (cards.size > 0) {
    // ONE query for all nine, not one per card.
    const owned = await db
      .selectFrom('collection')
      .select('hamster_id')
      .where('user_id', '=', userId)
      .where('hamster_id', 'in', [...cards])
      .execute();

    const ownedIds = new Set(owned.map((row) => row.hamster_id));
    const missing = [...cards].find((id) => !ownedIds.has(id));
    if (missing !== undefined) {
      // The offending id goes in the message: the error body is `{code,
      // message}` and nothing else, and C needs to know WHICH card to remove
      // from the editor. Nothing secret about it — the player sent it.
      throw apiError('CARD_NOT_OWNED', `You do not own the card ${missing}.`);
    }
  }

  await db.transaction().execute(async (trx) => {
    // `title` absent and `title: null` both clear it. For a full replacement
    // those two mean the same thing — unlike PATCH /me, where absent means
    // "leave it alone".
    await trx
      .updateTable('user')
      .set({ showcase_title: body.title ?? null })
      .where('id', '=', userId)
      .execute();

    // Delete-then-insert, inside the transaction. Outside it, a failing INSERT
    // leaves the player with an empty showcase and no way to know what was in
    // it.
    await trx.deleteFrom('showcase_slot').where('user_id', '=', userId).execute();

    if (slots.length > 0) {
      await trx
        .insertInto('showcase_slot')
        .values(
          slots.map((slot) => ({
            user_id: userId,
            position: slot.position,
            hamster_id: slot.hamster_id,
          })),
        )
        .execute();
    }
  });

  return loadShowcase(db, userId);
}

/**
 * Empties one slot (7.8). The `collection` row is untouched: the player still
 * owns the hamster, it is simply no longer on display.
 *
 * `PUT` stays the atomic save for a rearrangement — the 3x3 editor must not
 * call this nine times, which would be nine round trips and a half-rearranged
 * showcase if one of them failed.
 */
export async function clearShowcaseSlot(userId: string, position: number): Promise<void> {
  const result = await db
    .deleteFrom('showcase_slot')
    // Scoped by the token's user id, so a position only ever addresses the
    // caller's own showcase.
    .where('user_id', '=', userId)
    .where('position', '=', position)
    .executeTakeFirst();

  // Nothing deleted means that slot was already empty. 404, not 204: the
  // contract distinguishes "emptied" from "there was nothing there".
  if (Number(result.numDeletedRows) === 0) throw apiError('NOT_FOUND');
}
