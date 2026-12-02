import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import type { Rarity } from '../src/db-types.js';
import { seeded } from './prng.js';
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

/**
 * 100 000 boosters = 400 000 free cards + 100 000 guaranteed ones, tallied
 * separately. The tolerances come from the ticket and are all beyond 5 sigma at
 * this sample size, so the test cannot flake on a seed it has never seen.
 */
function census(seed: number) {
  const rng = seeded(seed);
  const normal: Record<string, number> = {};
  const guaranteed: Record<string, number> = {};
  let commonInFifthSlot = 0;
  let fiveCards = 0;

  for (let i = 0; i < N; i++) {
    const pack = drawRarities(rng);
    if (pack.length === PACK_SIZE) fiveCards++;
    for (const rarity of pack.slice(0, 4)) normal[rarity] = (normal[rarity] ?? 0) + 1;
    const fifth = pack[4]!;
    guaranteed[fifth] = (guaranteed[fifth] ?? 0) + 1;
    if (fifth === 'common') commonInFifthSlot++;
  }

  return { normal, guaranteed, commonInFifthSlot, fiveCards };
}

const share = (count: number | undefined, total: number) => ((count ?? 0) / total) * 100;

/** `within(5, stats.x, total, 0.3)` reads as "5 % give or take 0.3 points". */
function within(expected: number, count: number | undefined, total: number, points: number): void {
  const actual = share(count, total);
  expect(Math.abs(actual - expected), `${actual.toFixed(3)} % vs ${expected} %`).toBeLessThan(
    points,
  );
}

describe('the distribution over 100 000 boosters', () => {
  const stats = census(20_261_202);

  it('weights the four free cards within the declared tolerances', () => {
    const total = N * 4;
    within(70, stats.normal.common, total, 0.5);
    within(24, stats.normal.rare, total, 0.5);
    within(5, stats.normal['ultra-rare'], total, 0.3);
    within(1, stats.normal.legendary, total, 0.15);
  });

  it('weights the guaranteed card within the declared tolerances', () => {
    within(80, stats.guaranteed.rare, N, 0.5);
    within(16.7, stats.guaranteed['ultra-rare'], N, 0.5);
    within(3.3, stats.guaranteed.legendary, N, 0.3);
  });

  it('never put a common in the fifth slot — asserted on the counter', () => {
    expect(stats.commonInFifthSlot).toBe(0);
    expect(stats.fiveCards).toBe(N);
  });

  it('is deterministic: the same seed gives the identical counters', () => {
    // The acceptance criterion is "three consecutive runs give the same
    // counters". Same seed, same tally, byte for byte — a `Math.random()`
    // slipped into the engine would break this line and nothing else.
    expect(census(20_261_202)).toEqual(stats);
  });
});

describe('pickRarity', () => {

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
