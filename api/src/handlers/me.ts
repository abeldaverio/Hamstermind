import type { App } from '../app.js';
import { hashPassword, verifyPassword } from '../auth/password.js';
import { db } from '../db.js';
import { rethrowUserConflict } from '../db-errors.js';
import { apiError } from '../errors.js';
import { computeAccrual } from '../packs/accrual.js';
import { deleteMeRoute, getMeRoute, updateMeRoute } from '../routes/me.js';
import { normaliseEmail, normalisePseudo } from '../schemas/identity.js';
import type { Me } from '../schemas/me.js';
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

/**
 * The body of `GET /me`, which `PATCH /me` returns too — the contract says the
 * two answer the same shape, so they must come from the same code or one of
 * them will eventually be missing a field.
 *
 * Throws 401 when the row is gone: the token is validly signed but `sub` points
 * at nobody, because the account was deleted through `DELETE /me` while the app
 * still held the token. A JWT cannot be revoked, so this IS the revocation —
 * and it has to be 401, not 404, or B's launch check (4.8) reads a deleted
 * account as a routing bug instead of "log in again".
 */
async function loadMe(userId: string): Promise<Me> {
  const row = await db
    .selectFrom('user')
    .select(['id', 'pseudo', 'email', 'pack_credit', 'last_accrual_at', 'showcase_title'])
    .where('id', '=', userId)
    .executeTakeFirst();

  if (row === undefined) throw apiError('INVALID_CREDENTIALS', 'Invalid or expired token.');

  /**
   * READ-ONLY, deliberately.
   *
   * Persisting the accrued credits here is tempting and wrong: it puts a second
   * writer on `pack_credit` and `last_accrual_at`, one without the row lock of
   * 5.3, and a GET racing an opening is how a credit gets lost or spent twice.
   * Only POST /me/packs/open writes them.
   */
  const accrual = computeAccrual(row.pack_credit, new Date(row.last_accrual_at as Date));

  return {
    id: row.id,
    pseudo: row.pseudo,
    email: row.email,
    pack_credit: accrual.pack_credit,
    next_pack_in_seconds: accrual.next_pack_in_seconds,
    // null, never '': the column is nullable and C branches on null to decide
    // whether to show the title row at all.
    showcase_title: row.showcase_title,
    completion: await completionFor(userId),
  };
}

/**
 * Reads the stored hash and verifies a password against it, for the two
 * endpoints that re-ask for it before a sensitive change.
 *
 * Same 401 for a wrong password and a missing row, same message: there is
 * nothing to disclose here, and the caller already holds a token.
 */
async function requirePassword(userId: string, plain: string): Promise<void> {
  const row = await db
    .selectFrom('user')
    .select('password_hash')
    .where('id', '=', userId)
    .executeTakeFirst();

  const ok = row !== undefined && (await verifyPassword(row.password_hash, plain));
  if (!ok) throw apiError('INVALID_CREDENTIALS');
}

export function mountMeHandlers(app: App): void {
  app.openapi(getMeRoute, async (c) => c.json(await loadMe(c.get('user').id), 200));

  app.openapi(updateMeRoute, async (c) => {
    const { id } = c.get('user');
    const body = c.req.valid('json');

    // Credentials first: a wrong current_password must not have written
    // anything by the time it answers 401.
    if (body.current_password !== undefined) await requirePassword(id, body.current_password);

    /**
     * THE ALLOWLIST IS THE POINT OF THIS TICKET.
     *
     * Built key by key from the validated output, never `set(body)` and never a
     * spread: a pass-through object is how `{"pack_credit": 99}` ends up
     * written. zod already strips unknown keys, so this is the second line of
     * that defence — and the one that still holds if someone later relaxes the
     * schema.
     *
     * `showcase_title` is checked against `undefined`, not for truthiness:
     * `null` is a meaningful value here (clear the title) and `''` is a legal
     * one, and both are falsy.
     */
    const changes: {
      pseudo?: string;
      email?: string;
      showcase_title?: string | null;
      password_hash?: string;
    } = {};
    if (body.pseudo !== undefined) changes.pseudo = normalisePseudo(body.pseudo);
    if (body.email !== undefined) changes.email = normaliseEmail(body.email);
    if (body.showcase_title !== undefined) changes.showcase_title = body.showcase_title;
    // The schema guarantees current_password came with it, and it was verified
    // above. Re-hashed with the same parameters as registration, by the same
    // function.
    if (body.new_password !== undefined) {
      changes.password_hash = await hashPassword(body.new_password);
    }

    // A body of nothing but `current_password` is legal per the frozen schema
    // (it satisfies "at least one field") but has nothing to write, and Kysely
    // rejects an empty `set()`. Answer the current profile rather than a 500.
    if (Object.keys(changes).length > 0) {
      try {
        await db.updateTable('user').set(changes).where('id', '=', id).execute();
      } catch (err) {
        // EMAIL_TAKEN or PSEUDO_TAKEN. Sending your OWN unchanged email back
        // does not trip the constraint, so it comes back 200 — see
        // src/db-errors.ts.
        rethrowUserConflict(err);
      }
    }

    return c.json(await loadMe(id), 200);
  });

  app.openapi(deleteMeRoute, async (c) => {
    const { id } = c.get('user');

    await requirePassword(id, c.req.valid('json').password);

    // One statement. `collection`, `pack_opening` and `showcase_slot` all
    // reference "user" with ON DELETE CASCADE (and `pack_opening_card` cascades
    // from `pack_opening`), which is why deleting an account is possible at all
    // — the v1 schema's NO ACTION made it impossible.
    await db.deleteFrom('user').where('id', '=', id).execute();

    // 204 with no body. The token stays validly signed until it expires; every
    // later call answers 401 because loadMe finds no row.
    return c.body(null, 204);
  });
}
