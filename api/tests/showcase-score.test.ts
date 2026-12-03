import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import type { Rarity } from '../src/db-types.js';
import {
  RARITY_WEIGHT,
  SHOWCASE_SCORE_MAX,
  SHOWCASE_SLOTS,
  computeShowcaseScore,
} from '../src/showcase/score.js';

/** Pure function: no database, no HTTP, nothing to clean up. */
const times = (rarity: Rarity, n: number): Rarity[] => Array.from({ length: n }, () => rarity);

describe('computeShowcaseScore', () => {
  it('scores an empty showcase 0', () => {
    expect(computeShowcaseScore([])).toBe(0);
  });

  it('scores nine commons 9 and nine legendaries 270', () => {
    expect(computeShowcaseScore(times('common', SHOWCASE_SLOTS))).toBe(9);
    expect(computeShowcaseScore(times('legendary', SHOWCASE_SLOTS))).toBe(270);
    expect(SHOWCASE_SCORE_MAX).toBe(270);
  });

  it('sums a mixed showcase', () => {
    // 30 + 10 + 3 + 1
    expect(computeShowcaseScore(['legendary', 'ultra-rare', 'rare', 'common'])).toBe(44);
  });

  it('scores a partial showcase on its filled slots alone', () => {
    // Four cards out of nine: the five empty positions are absent from the
    // input, not passed as nulls that would need to be worth 0 by accident.
    expect(computeShowcaseScore(['legendary', 'legendary', 'rare', 'common'])).toBe(64);
  });

  it('cannot exceed 270 for nine cards, whatever the mix', () => {
    const rarities: Rarity[] = ['common', 'rare', 'ultra-rare', 'legendary'];
    for (let i = 0; i < 2000; i++) {
      const hand = Array.from(
        { length: SHOWCASE_SLOTS },
        () => rarities[Math.floor(Math.random() * rarities.length)]!,
      );
      expect(computeShowcaseScore(hand)).toBeLessThanOrEqual(SHOWCASE_SCORE_MAX);
    }
  });

  it('is order-independent and never mutates its input', () => {
    const hand: Rarity[] = ['common', 'legendary', 'rare'];
    const copy = [...hand];
    expect(computeShowcaseScore(hand)).toBe(computeShowcaseScore([...hand].reverse()));
    expect(hand).toEqual(copy);
  });

  it('throws instead of returning NaN on a rarity it does not know', () => {
    // The hyphen trap: `ultraRare` or a new enum value added to the database
    // only would otherwise score `undefined`, i.e. NaN in the JSON response,
    // which lands on the client as a crash far from the mistake.
    expect(() => computeShowcaseScore(['ultraRare' as Rarity])).toThrow(/no weight for rarity/);
    expect(Number.isNaN(computeShowcaseScore(['ultra-rare']))).toBe(false);
  });

  it('spells the four rarities exactly as the database enum does', () => {
    expect(Object.keys(RARITY_WEIGHT).sort()).toEqual(
      ['common', 'legendary', 'rare', 'ultra-rare'].sort(),
    );
    expect(RARITY_WEIGHT).toEqual({ common: 1, rare: 3, 'ultra-rare': 10, legendary: 30 });
  });

  it('keeps the weights 1/3/10/30 in exactly one file of src/', () => {
    // The acceptance criterion, asserted rather than grepped by hand: the same
    // weights repeated in a SQL expression are what makes two screens disagree.
    const hits: string[] = [];
    const walk = (dir: string) => {
      for (const entry of readdirSync(dir)) {
        const path = join(dir, entry);
        if (statSync(path).isDirectory()) {
          walk(path);
          continue;
        }
        if (!path.endsWith('.ts')) continue;
        const source = readFileSync(path, 'utf8');
        // The signature of the table: the two unmistakable weights together.
        if (source.includes("'ultra-rare': 10") || source.includes('legendary: 30')) {
          hits.push(path);
        }
      }
    };
    walk(new URL('../src', import.meta.url).pathname);

    expect(hits.map((h) => h.split('/src/')[1])).toEqual(['showcase/score.ts']);
  });
});
