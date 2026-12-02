/**
 * A seeded PRNG for the tests, shared by the distribution and the draw suites.
 *
 * `Math.random()` in a distribution test is flaky by construction: it passes
 * today and breaks CI next week, with no code change to blame. Injecting this
 * instead is the entire reason the draw engine takes its randomness as a
 * parameter.
 *
 * mulberry32: 32 bits of state, uniform enough for a chi-square over 100 000
 * draws, and short enough to read. A failing draw can be replayed from its seed.
 */
export function seeded(seed: number): () => number {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}
