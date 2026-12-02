/**
 * Translating Postgres rejections into contract errors.
 *
 * Shared by `POST /auth/register` (4.1) and `PATCH /me` (4.9), which both have
 * to tell an email clash from a pseudo clash.
 */
import { apiError } from './errors.js';

/** Postgres `unique_violation`. */
export const UNIQUE_VIOLATION = '23505';

type UniqueViolation = { code: string; constraint?: string | undefined };

/**
 * `pg` errors are plain objects as far as the type system is concerned, and
 * Kysely passes the driver's error through untouched. Narrowing by hand rather
 * than with `instanceof DatabaseError` keeps this working whichever copy of
 * `pg` in the tree the error came from.
 */
export function isUniqueViolation(err: unknown): err is UniqueViolation {
  return (
    typeof err === 'object' &&
    err !== null &&
    (err as { code?: unknown }).code === UNIQUE_VIOLATION
  );
}

/**
 * Rethrows a unique violation on `"user"` as the error the contract promises,
 * and anything else untouched.
 *
 * NO `select` BEFORE THE WRITE. Checking uniqueness first leaves a window in
 * which two simultaneous requests both pass the check and one gets a 500; the
 * constraint is the guarantee, this only translates its rejection. The
 * CONSTRAINT NAME is the only thing that says which field clashed, and B's form
 * (4.6) needs that to know which input to mark.
 *
 * Worth knowing for `PATCH /me`: sending your own unchanged email back does NOT
 * violate the constraint — Postgres compares a row against the others, not
 * against itself — so no `where('id', '!=', userId)` exclusion is needed
 * anywhere. That exclusion only matters to a pre-check, which is exactly what
 * this replaces.
 */
export function rethrowUserConflict(err: unknown): never {
  if (isUniqueViolation(err)) {
    if (err.constraint === 'user_pseudo_unique') throw apiError('PSEUDO_TAKEN');
    if (err.constraint === 'user_email_unique') throw apiError('EMAIL_TAKEN');
  }
  throw err;
}
