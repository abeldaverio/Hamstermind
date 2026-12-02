import { z } from '@hono/zod-openapi';

/**
 * The two identity fields of the contract, defined once.
 *
 * They were `z.string().min(3).max(255)` and `z.email()` in three separate
 * places (RegisterBody, UpdateMeBody, the `{pseudo}` path parameter). Three
 * copies of the same rule is three chances for the spec to declare two
 * different pseudos for the same field.
 */

/**
 * The pseudo is a URL identifier: it is the path segment of
 * `GET /users/{pseudo}`. A pseudo containing a space, a `/` or a `.` would
 * produce a public profile nobody can reach, so the character set is restricted
 * here, at the only two places a pseudo is written, instead of being escaped at
 * every place one is read.
 */
export const PSEUDO_PATTERN = /^[a-zA-Z0-9_-]+$/;

/** 3–24 characters. 255 is the width of the column, not a usable display name. */
export const PseudoSchema = z
  .string()
  .min(3)
  .max(24)
  .regex(PSEUDO_PATTERN, 'may only contain letters, digits, "-" and "_"');

/** `max(255)` is the column width: a longer value is a Postgres 22001, i.e. a 500. */
export const EmailSchema = z.email().max(255);

/**
 * Pseudos are stored and compared in lowercase.
 *
 * Postgres's UNIQUE is case-sensitive, so without this `Gauthier` and
 * `gauthier` are two accounts with two public profiles, and
 * `GET /users/Gauthier` answers 404 to the holder of `gauthier`. Normalising on
 * the way in costs the capitals of a display name and buys a case-insensitive
 * identifier with no second index, no citext and no schema change.
 *
 * Every read of `user.pseudo` BY VALUE must go through this too — in particular
 * `GET /users/{pseudo}` (issue 7.3) and `PATCH /me` (issue 4.9).
 */
export function normalisePseudo(pseudo: string): string {
  return pseudo.toLowerCase();
}

/**
 * Emails are stored and compared in lowercase, for the same reason: the account
 * is looked up by email at login, and `A@b.com` registering then failing to log
 * in as `a@b.com` is the same bug as the pseudo one.
 *
 * RFC 5321 does make the local part case-sensitive, so this can in theory
 * collapse two distinct mailboxes into one account. No real provider treats
 * them as distinct, nothing in this project sends mail, and the alternative is
 * deciding the question later as a data migration.
 */
export function normaliseEmail(email: string): string {
  return email.toLowerCase();
}
