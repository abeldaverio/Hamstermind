import type { Rarity } from '../db-types.js';

/**
 * The showcase score (7.2) — what turns the showcase into a curation goal
 * rather than decoration.
 *
 * Consumed by `PUT /me/showcase` (7.1) and `GET /users/{pseudo}` (7.3), and
 * displayed by C on both the profile (7.4) and the public view (7.6). So it is
 * a pure function with a single implementation: a second copy in a SQL
 * expression would eventually disagree with this one, and two screens would
 * show two scores for the same showcase.
 */

/**
 * The weight table, and the ONLY place these four numbers appear in `src/`.
 *
 * `ultra-rare` is spelled with a hyphen, exactly as in the PostgreSQL enum and
 * in the frozen contract. An `ultraRare` or `ultra_rare` key anywhere along the
 * chain makes the lookup fall through to `undefined` and puts a `NaN` in the
 * JSON response — which serialises as `null` and crashes a non-nullable Kotlin
 * field, far from the mistake.
 */
export const RARITY_WEIGHT: Readonly<Record<Rarity, number>> = {
  common: 1,
  rare: 3,
  'ultra-rare': 10,
  legendary: 30,
};

/** Nine positions, the 3x3 grid of the frozen contract. */
export const SHOWCASE_SLOTS = 9;

/** 9 legendary cards. Nothing can score higher, which is what makes 270 meaningful. */
export const SHOWCASE_SCORE_MAX = SHOWCASE_SLOTS * RARITY_WEIGHT.legendary;

/**
 * The sum of the weights of the cards actually ON DISPLAY.
 *
 * It takes the rarities of the FILLED slots, not nine values some of which
 * would be null: an empty slot does not score 0 by a typing accident, it simply
 * does not enter the sum. An empty showcase scores 0 because the sum of nothing
 * is 0.
 */
export function computeShowcaseScore(rarities: readonly Rarity[]): number {
  return rarities.reduce((total, rarity) => {
    // Typed as possibly undefined on purpose: the annotation is what makes the
    // guard below legitimate rather than dead code, and a rarity added to the
    // database enum without being added here must fail loudly instead of
    // silently scoring NaN.
    const weight: number | undefined = RARITY_WEIGHT[rarity];
    if (weight === undefined) {
      throw new Error(`no weight for rarity "${rarity}": the table and the enum have drifted`);
    }
    return total + weight;
  }, 0);
}
