import { env } from '../env.js';

/**
 * Lazy booster accrual — the one place the formula lives.
 *
 * There is no cron job in this project: credits are not written on a timer,
 * they are DERIVED from `user.last_accrual_at` on every read. `GET /me` (4.3)
 * computes them to display, `POST /me/packs/open` (5.3) computes them to spend
 * and is the only writer.
 *
 * Both must agree exactly. If EPIC-5 reimplements this formula, the countdown
 * the player watches and the credit actually debited drift apart, and the bug
 * reads as "the API ate my booster".
 */

/**
 * Stock ceiling. Without it, an account left alone for a month accrues
 * thousands of credits and the player opens the entire catalogue in one sitting.
 */
export const PACK_CREDIT_CAP = 10;

export type Accrual = {
  /** Credits available right now: stored + accrued, capped. */
  pack_credit: number;
  /** Seconds until the next credit. 0 at the cap — nothing more will accrue. */
  next_pack_in_seconds: number;
};

/**
 * Pure: takes the row's two fields and the current time, returns what to
 * display. It reads nothing and writes nothing, which is what lets `GET /me`
 * stay read-only.
 *
 * `now` is a parameter so the tests can move time instead of sleeping.
 */
export function computeAccrual(
  storedCredit: number,
  lastAccrualAt: Date,
  now: Date = new Date(),
): Accrual {
  const interval = env.PACK_INTERVAL_MS;

  // Clamped at 0: a `last_accrual_at` in the future (clock skew between the
  // container and the host, or a row edited by hand in psql) would otherwise
  // give a negative `gained` and SILENTLY REMOVE credits the player owns.
  const elapsed = Math.max(0, now.getTime() - lastAccrualAt.getTime());

  const gained = Math.floor(elapsed / interval);
  const credit = Math.min(PACK_CREDIT_CAP, storedCredit + gained);

  // At the cap nothing accrues, so there is no next credit to count down to.
  // Returning the remaining interval here would make B display a timer that
  // reaches zero and changes nothing.
  if (credit >= PACK_CREDIT_CAP) return { pack_credit: credit, next_pack_in_seconds: 0 };

  // The remainder, not a whole interval: 5.3 advances `last_accrual_at` by
  // `gained * interval` rather than to `now`, so the partial progress survives
  // an opening and this countdown keeps running straight through it.
  const remainingMs = interval - (elapsed % interval);
  return { pack_credit: credit, next_pack_in_seconds: Math.ceil(remainingMs / 1000) };
}
