import { getCompletion } from '../catalogue/completion.js';
import { db } from '../db.js';
import { apiError } from '../errors.js';
import { normalisePseudo } from '../schemas/identity.js';
import type { PublicProfile } from '../schemas/showcase.js';
import { loadShowcase } from './replace.js';

/**
 * The public profile (7.3) — what makes a showcase worth building. Without this
 * route a showcase is visible to its owner alone and serves no purpose, and it
 * is reachable with **no token at all**, so it can be shown from a browser
 * during the presentation.
 */

/**
 * THE PRIVACY PITFALL OF THE WHOLE PROJECT, and the reason this function exists
 * rather than a handler returning a row.
 *
 * This route is public and starts from the `user` table, which holds `email`
 * and `password_hash`. One `select *`, one `return user`, even a partial
 * spread, and every player's email becomes scrapable by anyone who knows a
 * pseudo — an exposed argon2 hash is worse still. So:
 *
 *   1. the SELECT lists three columns, and `password_hash` is not among them;
 *   2. the returned object is built field by field, never from the row;
 *   3. `tests/users-public.test.ts` asserts the serialised JSON contains none
 *      of the strings `email`, `password_hash`, `pack_credit`,
 *      `last_accrual_at` — so the regression cannot be reintroduced quietly.
 */
export async function getPublicProfile(pseudo: string): Promise<PublicProfile> {
  const user = await db
    .selectFrom('user')
    .select(['id', 'pseudo', 'created_at'])
    // Pseudos are stored lowercase, so the lookup normalises too: /users/Gauthier
    // and /users/gauthier are the same player. Without this, a profile link
    // typed with a capital letter 404s on an account that exists.
    .where('pseudo', '=', normalisePseudo(pseudo))
    .executeTakeFirst();

  if (user === undefined) throw apiError('NOT_FOUND');

  // Both shared with the authenticated endpoints: `GET /me` computes the same
  // completion and `PUT /me/showcase` returns the same showcase, so the public
  // page can never disagree with the owner's own view.
  const [completion, showcase] = await Promise.all([
    getCompletion(db, user.id),
    loadShowcase(db, user.id),
  ]);

  return {
    pseudo: user.pseudo,
    // TIMESTAMPTZ -> ISO 8601 UTC. Returning the Date as-is would serialise in
    // whatever the server's local time happens to be.
    created_at: new Date(user.created_at as Date).toISOString(),
    completion_percent: completion.percent,
    showcase,
  };
}
