import { env } from '../env.js';

/**
 * Lazy booster accrual — the one place the formula lives (5.2).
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
 *
 * 5, lowered from 10: a full stock is then about one sitting of openings, and
 * a player who stays away for a day comes back to 5 boosters, not 10. Mirrored
 * by `PACK_CREDIT_CAP` in the Android app (booster/BoosterUiState.kt), which
 * only uses it for display: change both together.
 *
 * No migration is needed when it goes down: a row stored above the cap is
 * clamped by `Math.min` below on its next read, and the first opening writes
 * the clamped value back.
 */
export const PACK_CREDIT_CAP = 5;

export type Accrual = {
  /** Credits available right now: stored + accrued, capped. */
  pack_credit: number;
  /** Seconds until the next credit. 0 at the cap — nothing more will accrue. */
  next_pack_in_seconds: number;
  /**
   * The anchor to persist, NOT the one that was read. Only 5.3 writes it;
   * `GET /me` computes it and throws it away, which is what keeps the GET
   * read-only.
   */
  last_accrual_at: Date;
};

/**
 * Pure: every input is a parameter, including the clock and the interval. It
 * reads no environment and no system time, so a test moves time instead of
 * sleeping and `PACK_INTERVAL_MS` never has to be stubbed.
 */
export function accrue(
  storedCredit: number,
  lastAccrualAt: Date,
  now: Date,
  intervalMs: number,
): Accrual {
  // Clamped at 0: a `last_accrual_at` in the future (clock skew between the
  // container and the host, or a row edited by hand in psql) would otherwise
  // give a negative `gained` and SILENTLY REMOVE credits the player owns.
  const elapsed = Math.max(0, now.getTime() - lastAccrualAt.getTime());

  const gained = Math.floor(elapsed / intervalMs);
  const credit = Math.min(PACK_CREDIT_CAP, storedCredit + gained);

  // At the cap, time stops counting: the anchor is reset to `now` and nothing
  // is banked. Advancing it by `gained * intervalMs` here instead would keep
  // crediting an account that is already full, and the overflow would pour out
  // the instant the player spends one — three hours away, open one pack, get
  // the whole stock back. The countdown is 0 for the same reason: returning the remaining
  // interval would make B display a timer that reaches zero and changes nothing.
  if (credit >= PACK_CREDIT_CAP) {
    return { pack_credit: credit, next_pack_in_seconds: 0, last_accrual_at: now };
  }

  // THE TRAP OF THE WHOLE PROJECT. The anchor advances by the time actually
  // CONSUMED, never to `now`. At 25 min with a 10 min interval the player has
  // earned 2 credits and banked 5 min towards the third; moving the anchor to
  // `now` steals those 5 min on every single request, so a player who refreshes
  // every 9 min would never receive a single booster.
  const anchor = new Date(lastAccrualAt.getTime() + gained * intervalMs);

  // Equal to `anchor + intervalMs - now` in the normal case, and still sane for
  // an anchor in the future, where that subtraction would exceed one interval.
  const remainingMs = intervalMs - (elapsed % intervalMs);

  return {
    pack_credit: credit,
    next_pack_in_seconds: Math.ceil(remainingMs / 1000),
    last_accrual_at: anchor,
  };
}

/**
 * `accrue` wired to this process: the configured interval and the real clock.
 * The handlers call this one, so the interval is read in exactly one place.
 */
export function computeAccrual(
  storedCredit: number,
  lastAccrualAt: Date,
  now: Date = new Date(),
): Accrual {
  return accrue(storedCredit, lastAccrualAt, now, env.PACK_INTERVAL_MS);
}
