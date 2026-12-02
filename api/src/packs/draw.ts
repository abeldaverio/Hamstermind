import type { Rarity } from '../db-types.js';

/**
 * The draw rules (5.1) — the most precise game rule in the project, and the
 * one place they are written down.
 *
 * Deliberately pure and database-free: randomness comes in as a parameter, so
 * the distribution can be checked over 100 000 draws without a Postgres in
 * sight. Resolving a rarity to an actual card is the job of `cards.ts`, which
 * is the only half that needs a connection.
 */

/** A booster is always five cards. */
export const PACK_SIZE = 5;

export type Weights = Readonly<Partial<Record<Rarity, number>>>;

/** The four cards drawn freely: 70 / 24 / 5 / 1 %, since the weights sum to 100. */
export const WEIGHTS_NORMAL: Weights = {
  common: 70,
  rare: 24,
  'ultra-rare': 5,
  legendary: 1,
};

/**
 * The fifth card is guaranteed rare or better.
 *
 * These are the SAME raw weights with `common` removed, not the rounded
 * percentages. Renormalised over 30 they give 80 / 16.67 / 3.33 %. Writing
 * `{ rare: 80, 'ultra-rare': 17, legendary: 3 }` instead looks equivalent and
 * is not: the rounding shifts probability between tiers, and a legendary is
 * rare enough that the error is invisible in testing and permanent in play.
 */
export const WEIGHTS_GUARANTEED: Weights = {
  rare: 24,
  'ultra-rare': 5,
  legendary: 1,
};

/**
 * One weighted pick. `rng` must return a float in [0, 1) — `Math.random` in
 * production, a seeded generator in the tests.
 */
export function pickRarity(weights: Weights, rng: () => number): Rarity {
  const entries = Object.entries(weights) as [Rarity, number][];
  const total = entries.reduce((sum, [, weight]) => sum + weight, 0);

  let roll = rng() * total;
  for (const [rarity, weight] of entries) {
    roll -= weight;
    if (roll < 0) return rarity;
  }

  // Unreachable for an rng that honours [0, 1), and a one-line insurance
  // against the one that does not: `rng() === 1` would otherwise fall through
  // and return undefined, i.e. a card with no rarity at the top of a booster.
  return entries[entries.length - 1]![0];
}

/**
 * The five rarities of one booster, in reveal order: four free draws then the
 * guaranteed one.
 *
 * The guaranteed card is LAST on purpose — B reveals the cards in order, and
 * the best one closing the animation is the whole point of the fifth slot.
 */
export function drawRarities(rng: () => number): Rarity[] {
  const rarities: Rarity[] = [];
  for (let i = 0; i < PACK_SIZE - 1; i++) rarities.push(pickRarity(WEIGHTS_NORMAL, rng));
  rarities.push(pickRarity(WEIGHTS_GUARANTEED, rng));
  return rarities;
}
