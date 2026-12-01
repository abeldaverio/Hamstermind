import { describe, expect, it } from 'vitest';
import { env } from '../src/env.js';
import { PACK_CREDIT_CAP, computeAccrual } from '../src/packs/accrual.js';

/**
 * Pure unit tests: no database, no HTTP. This formula is shared by GET /me
 * (4.3, read-only) and POST /me/packs/open (5.3, the only writer), and the two
 * drifting apart is the bug these pin down.
 */
const INTERVAL = env.PACK_INTERVAL_MS;
const NOW = new Date('2026-12-02T12:00:00Z');
const ago = (ms: number) => new Date(NOW.getTime() - ms);

describe('computeAccrual', () => {
  it('accrues nothing before a full interval has elapsed', () => {
    expect(computeAccrual(1, ago(INTERVAL - 1000), NOW).pack_credit).toBe(1);
  });

  it('accrues one credit per whole interval', () => {
    expect(computeAccrual(1, ago(INTERVAL), NOW).pack_credit).toBe(2);
    expect(computeAccrual(1, ago(INTERVAL * 3), NOW).pack_credit).toBe(4);
    expect(computeAccrual(0, ago(INTERVAL * 7), NOW).pack_credit).toBe(7);
  });

  it(`caps at ${PACK_CREDIT_CAP}, however long the account sat idle`, () => {
    expect(computeAccrual(1, ago(INTERVAL * 50), NOW).pack_credit).toBe(PACK_CREDIT_CAP);
    expect(computeAccrual(1, ago(INTERVAL * 100_000), NOW).pack_credit).toBe(PACK_CREDIT_CAP);
  });

  it('reports 0 seconds at the cap, so no countdown runs for nothing', () => {
    expect(computeAccrual(PACK_CREDIT_CAP, ago(0), NOW).next_pack_in_seconds).toBe(0);
    expect(computeAccrual(1, ago(INTERVAL * 50), NOW).next_pack_in_seconds).toBe(0);
  });

  it('counts down the remainder, not a whole interval', () => {
    // 2.5 intervals elapsed: 2 credits gained, half an interval still to go.
    const { pack_credit, next_pack_in_seconds } = computeAccrual(1, ago(INTERVAL * 2.5), NOW);
    expect(pack_credit).toBe(3);
    expect(next_pack_in_seconds).toBe(INTERVAL / 2 / 1000);
  });

  it('never returns a fractional number of seconds', () => {
    for (const offset of [1, 999, 1001, INTERVAL / 3, INTERVAL - 1]) {
      const { next_pack_in_seconds } = computeAccrual(0, ago(offset), NOW);
      expect(Number.isInteger(next_pack_in_seconds), `offset ${offset}`).toBe(true);
    }
  });

  it('never removes credits when last_accrual_at is in the future', () => {
    // Clock skew between the container and the host, or a row edited by hand.
    const future = new Date(NOW.getTime() + INTERVAL * 5);
    const result = computeAccrual(3, future, NOW);
    expect(result.pack_credit).toBe(3);
    expect(result.next_pack_in_seconds).toBe(INTERVAL / 1000);
  });

  it('is pure: the same inputs give the same answer and nothing is mutated', () => {
    const at = ago(INTERVAL * 2);
    const before = at.getTime();
    expect(computeAccrual(1, at, NOW)).toEqual(computeAccrual(1, at, NOW));
    expect(at.getTime()).toBe(before);
  });
});
