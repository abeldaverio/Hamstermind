import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import { env } from '../src/env.js';
import { PACK_CREDIT_CAP, accrue, computeAccrual } from '../src/packs/accrual.js';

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
    expect(computeAccrual(0, ago(INTERVAL * 4), NOW).pack_credit).toBe(4);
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

/**
 * The ticket's own numbers (5.2), at the production interval of 10 minutes
 * rather than `env.PACK_INTERVAL_MS`: `accrue` takes the interval as a
 * parameter precisely so these stay readable and independent of `api/.env`.
 */
describe('accrue — the anchor it hands back', () => {
  const TEN_MIN = 600_000;
  const T = new Date('2026-12-02T12:00:00Z');
  const at = (ms: number) => new Date(T.getTime() + ms);
  const min = (n: number) => n * 60_000;

  it('credits one pack after exactly one interval', () => {
    expect(accrue(0, T, at(min(10)), TEN_MIN).pack_credit).toBe(1);
  });

  it('THE TRAP: does not advance the anchor to now, so the remainder is banked', () => {
    // 9 min 59 s: nothing earned, and the anchor must not budge. Moving it to
    // `now` here is the bug that makes a player who refreshes every 9 minutes
    // wait forever.
    const early = accrue(0, T, at(min(9) + 59_000), TEN_MIN);
    expect(early.pack_credit).toBe(0);
    expect(early.last_accrual_at.getTime()).toBe(T.getTime());

    // 10 min 01 s: one credit, and the anchor lands on T + 10 min — NOT on now,
    // or that extra second is stolen on every request.
    const late = accrue(0, T, at(min(10) + 1000), TEN_MIN);
    expect(late.pack_credit).toBe(1);
    expect(late.last_accrual_at.getTime()).toBe(at(min(10)).getTime());
  });

  it('banks the leftover minutes across several intervals', () => {
    const r = accrue(0, T, at(min(25)), TEN_MIN);
    expect(r.pack_credit).toBe(2);
    expect(r.last_accrual_at.getTime()).toBe(at(min(20)).getTime());
    expect(r.next_pack_in_seconds).toBe(300);
  });

  it('freezes the clock at the cap: the anchor becomes now', () => {
    const now = at(min(180));
    const r = accrue(9, T, now, TEN_MIN);
    expect(r.pack_credit).toBe(PACK_CREDIT_CAP);
    expect(r.next_pack_in_seconds).toBe(0);
    expect(r.last_accrual_at.getTime()).toBe(now.getTime());
  });

  it('hands out no retroactive boosters after a long absence', () => {
    // Away for a week at the cap, then one opening. Without the freeze above,
    // the next call recomputes `gained` over the whole week and refills the
    // stock instantly.
    const now = at(min(7 * 24 * 60));
    const full = accrue(PACK_CREDIT_CAP, T, now, TEN_MIN);
    expect(full.pack_credit).toBe(PACK_CREDIT_CAP);

    // 5.3 persists that anchor, debits one credit, and a request one second
    // later sees one under the cap, not the cap again.
    const afterOpening = accrue(PACK_CREDIT_CAP - 1, full.last_accrual_at, new Date(now.getTime() + 1000), TEN_MIN);
    expect(afterOpening.pack_credit).toBe(PACK_CREDIT_CAP - 1);
    // A full interval minus the one second that has passed since the freeze:
    // the countdown restarts from the frozen anchor, not from the week away.
    expect(afterOpening.next_pack_in_seconds).toBe(599);
  });

  it('reads neither the clock nor the environment', () => {
    const source = readFileSync(new URL('../src/packs/accrual.ts', import.meta.url), 'utf8');
    const body = source.slice(source.indexOf('export function accrue'), source.indexOf('export function computeAccrual'));
    expect(body).not.toContain('Date.now');
    expect(body).not.toContain('new Date()');
    expect(body).not.toContain('process.env');
    expect(body).not.toContain('env.');
  });

  it('works at the demo interval of 30 s with no code change', () => {
    const r = accrue(0, T, at(95_000), 30_000);
    expect(r.pack_credit).toBe(3);
    expect(r.last_accrual_at.getTime()).toBe(at(90_000).getTime());
    expect(r.next_pack_in_seconds).toBe(25);
  });

  it(`caps at ${PACK_CREDIT_CAP} even at the demo interval, where 10 min would earn 20`, () => {
    // The reason this is worth its own case: at 600 000 ms the cap is reached
    // after 50 minutes and nobody waits that long by accident, so a broken
    // cap goes unnoticed. At 30 000 ms it is reached in 2.5 minutes, i.e.
    // during the presentation. 10 minutes at 30 s is 20 intervals.
    const r = accrue(0, T, at(min(10)), 30_000);
    expect(r.pack_credit).toBe(PACK_CREDIT_CAP);
    expect(r.next_pack_in_seconds).toBe(0);
    // At the cap the anchor freezes at now, so the unearned intervals are
    // not banked and cannot be collected later.
    expect(r.last_accrual_at.getTime()).toBe(at(min(10)).getTime());
  });

  it('is what computeAccrual applies, with the configured interval', () => {
    expect(computeAccrual(1, ago(INTERVAL * 2), NOW)).toEqual(
      accrue(1, ago(INTERVAL * 2), NOW, INTERVAL),
    );
  });
});
