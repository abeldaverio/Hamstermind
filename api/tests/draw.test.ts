import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import type { Rarity } from '../src/db-types.js';
import {
  PACK_SIZE,
  WEIGHTS_GUARANTEED,
  WEIGHTS_NORMAL,
  drawRarities,
  pickRarity,
} from '../src/packs/draw.js';

/**
 * Pure tests: no database, no HTTP, 100 000 draws in a few milliseconds. That
 * is the entire reason `draw.ts` knows nothing about Kysely — the distribution
 * of a gacha cannot be checked against a live table.
 */

/** mulberry32: a seeded PRNG, so a "random" test failure can be replayed. */
function seeded(seed: number): () => number {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

const N = 100_000;

function tally(rarities: Rarity[]): Record<string, number> {
  const counts: Record<string, number> = {};
  for (const rarity of rarities) counts[rarity] = (counts[rarity] ?? 0) + 1;
  return counts;
}

describe('the weight tables', () => {
  it('sums to 100 on the free draw, so the weights read as percentages', () => {
    expect(Object.values(WEIGHTS_NORMAL).reduce((a, b) => a + b, 0)).toBe(100);
  });

  it('makes all four rarities reachable: no weight is 0', () => {
    expect(Object.keys(WEIGHTS_NORMAL).sort()).toEqual(
      ['common', 'legendary', 'rare', 'ultra-rare'].sort(),
    );
    for (const [rarity, weight] of Object.entries(WEIGHTS_NORMAL)) {
      expect(weight, rarity).toBeGreaterThan(0);
    }
  });

  it('keeps the RAW weights on the guaranteed card, not the rounded percentages', () => {
    // 24 / 5 / 1 over 30 -> 80 %, 16.67 %, 3.33 %. The point of the assertion is
    // that the table is NOT { rare: 80, 'ultra-rare': 17, legendary: 3 }, whose
    // roundings shift probability between tiers.
    expect(WEIGHTS_GUARANTEED).toEqual({ rare: 24, 'ultra-rare': 5, legendary: 1 });
    const total = Object.values(WEIGHTS_GUARANTEED).reduce((a, b) => a + b, 0);
    expect((WEIGHTS_GUARANTEED.rare! / total) * 100).toBeCloseTo(80, 5);
    expect((WEIGHTS_GUARANTEED['ultra-rare']! / total) * 100).toBeCloseTo(16.667, 2);
    expect((WEIGHTS_GUARANTEED.legendary! / total) * 100).toBeCloseTo(3.333, 2);
  });
});

describe('pickRarity', () => {
  it('follows the declared weights within 1 % over 100 000 draws', () => {
    const rng = seeded(1);
    const counts = tally(Array.from({ length: N }, () => pickRarity(WEIGHTS_NORMAL, rng)));
    for (const [rarity, weight] of Object.entries(WEIGHTS_NORMAL)) {
      expect((counts[rarity]! / N) * 100, rarity).toBeCloseTo(weight, 0);
    }
  });

  it('maps the extremes of [0, 1) to the first and last tier', () => {
    expect(pickRarity(WEIGHTS_NORMAL, () => 0)).toBe('common');
    expect(pickRarity(WEIGHTS_NORMAL, () => 0.999999)).toBe('legendary');
  });

  it('survives an rng that returns exactly 1 instead of staying below it', () => {
    // Out of contract, but it must not return undefined: a card with no rarity
    // reaches the client as `null` and crashes C's non-nullable Kotlin field.
    expect(pickRarity(WEIGHTS_NORMAL, () => 1)).toBe('legendary');
  });
});

describe('drawRarities', () => {
  it('always returns five rarities', () => {
    const rng = seeded(7);
    for (let i = 0; i < 10_000; i++) expect(drawRarities(rng)).toHaveLength(PACK_SIZE);
  });

  it('never puts a common in the fifth slot, over 100 000 boosters', () => {
    const rng = seeded(42);
    const fifth: Rarity[] = [];
    for (let i = 0; i < N; i++) fifth.push(drawRarities(rng)[4]!);
    expect(fifth).toHaveLength(N);
    expect(fifth.includes('common')).toBe(false);

    // And the guaranteed slot still hits its own distribution.
    const counts = tally(fifth);
    expect((counts.rare! / N) * 100).toBeCloseTo(80, 0);
    expect((counts.legendary! / N) * 100).toBeCloseTo(3.3, 0);
  });

  it('is deterministic: the same seed replays the same boosters', () => {
    const a = seeded(99);
    const b = seeded(99);
    for (let i = 0; i < 100; i++) expect(drawRarities(a)).toEqual(drawRarities(b));
  });

  it('calls no Math.random of its own', () => {
    // If it did, the two runs above would diverge and a reported bad draw could
    // never be reproduced from its seed.
    const source = readFileSync(new URL('../src/packs/draw.ts', import.meta.url), 'utf8');
    // `Math.random` appears in a comment there, naming what the caller
    // injects; what must not appear is a CALL to it.
    expect(source).not.toContain('Math.random(');
  });

  it('can draw the same rarity five times — no de-duplication anywhere', () => {
    const allCommon = drawRarities(() => 0);
    expect(allCommon.slice(0, 4)).toEqual(['common', 'common', 'common', 'common']);
    expect(allCommon[4]).toBe('rare');
  });
});

describe('draw.ts stays database-free', () => {
  it('imports nothing but the Rarity type', () => {
    const source = readFileSync(new URL('../src/packs/draw.ts', import.meta.url), 'utf8');
    const imports = source.match(/^import .*$/gm) ?? [];
    expect(imports).toEqual(["import type { Rarity } from '../db-types.js';"]);
    for (const forbidden of ['kysely', '../db.js', 'pg']) {
      expect(source, forbidden).not.toContain(forbidden);
    }
  });
});
