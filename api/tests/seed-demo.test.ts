import { beforeAll, describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { db } from '../src/db.js';
import { getCompletion } from '../src/catalogue/completion.js';
import { SHOWCASE_SCORE_MAX, SHOWCASE_SLOTS } from '../src/showcase/score.js';
import {
  DEMO_EMAIL,
  DEMO_PASSWORD,
  DEMO_PSEUDO,
  seedDemo,
  type DemoSummary,
} from '../scripts/seed-demo.js';

/**
 * The demo account seed (8.1).
 *
 * This file runs the seed TWICE, in-process, and compares the database before
 * and after the second run. That is the whole point: the acceptance criterion
 * is not "it works", it is "running it again leaves exactly the same state",
 * and the two ways to fail it are a missing purge (a unique-violation on the
 * second run) and a non-deterministic draw (no crash, a different account, and
 * demo screenshots that no longer match the screen).
 *
 * UNLIKE EVERY OTHER TEST HERE, THIS ONE DOES NOT CLEAN UP. The other suites
 * delete their rows by prefix; this one deliberately leaves `demo` behind,
 * because the state it leaves is exactly the state `npm run seed:demo` is
 * supposed to produce. Wiping it would mean `npm test` silently destroys the
 * account the presentation runs on.
 */
const app = createApp({ mock: false });

/** Everything that must be identical across two runs, read from the database. */
async function fingerprint(userId: string) {
  const collection = await db
    .selectFrom('collection')
    .select(['hamster_id', 'amount', 'first_obtained_at'])
    .where('user_id', '=', userId)
    .orderBy('hamster_id')
    .execute();

  const slots = await db
    .selectFrom('showcase_slot')
    .innerJoin('hamsters', 'hamsters.id', 'showcase_slot.hamster_id')
    .select(['showcase_slot.position', 'showcase_slot.hamster_id', 'hamsters.rarity'])
    .where('showcase_slot.user_id', '=', userId)
    .orderBy('showcase_slot.position')
    .execute();

  const user = await db
    .selectFrom('user')
    .select(['pseudo', 'email', 'password_hash', 'showcase_title', 'pack_credit'])
    .where('id', '=', userId)
    .executeTakeFirstOrThrow();

  return {
    user,
    slots,
    // Timestamps are compared as text: two Date objects for the same instant
    // are not `toEqual`-identical if one came back from pg as a string.
    collection: collection.map((c) => ({
      hamster_id: c.hamster_id,
      amount: c.amount,
      first_obtained_at: new Date(c.first_obtained_at as Date).toISOString(),
    })),
  };
}

let first: DemoSummary;
let second: DemoSummary;
let firstState: Awaited<ReturnType<typeof fingerprint>>;
let secondState: Awaited<ReturnType<typeof fingerprint>>;

beforeAll(async () => {
  first = await seedDemo();
  firstState = await fingerprint(first.user_id);
  second = await seedDemo();
  secondState = await fingerprint(second.user_id);
}, 120_000);

describe('npm run seed:demo', () => {
  it('fills a collection of 224 distinct cards with 612 copies in all', () => {
    expect(first.distinct_cards).toBe(224);
    expect(first.copies).toBe(612);
  });

  it('lands between 78 % and 82 % completion', () => {
    expect(first.completion.percent).toBeGreaterThanOrEqual(78);
    expect(first.completion.percent).toBeLessThanOrEqual(82);
  });

  it('leaves the high rarities incomplete, so progression stays visible', () => {
    const { legendary, 'ultra-rare': ultra } = first.completion.by_rarity;
    expect(legendary.owned).toBeLessThan(legendary.total);
    expect(ultra.owned).toBeLessThan(ultra.total);
  });

  it('shows duplicates loudly: at least one card at 5 copies or more', () => {
    expect(first.duplicates).toBeGreaterThan(0);
    expect(first.highest_amount).toBeGreaterThanOrEqual(5);
  });

  it(`fills all ${SHOWCASE_SLOTS} slots, positions 1 to ${SHOWCASE_SLOTS} with no gap`, () => {
    expect(firstState.slots.map((s) => s.position)).toEqual([1, 2, 3, 4, 5, 6, 7, 8, 9]);
  });

  it('puts at least 3 legendary and 3 ultra-rare cards in the showcase', () => {
    const rarities = firstState.slots.map((s) => s.rarity);
    expect(rarities.filter((r) => r === 'legendary').length).toBeGreaterThanOrEqual(3);
    expect(rarities.filter((r) => r === 'ultra-rare').length).toBeGreaterThanOrEqual(3);
  });

  it('scores high without reaching the maximum, so the feature keeps a ceiling', () => {
    expect(first.showcase_score).toBeGreaterThan(SHOWCASE_SCORE_MAX / 2);
    expect(first.showcase_score).toBeLessThan(SHOWCASE_SCORE_MAX);
  });

  it('never holds the same card in two slots', () => {
    const ids = firstState.slots.map((s) => s.hamster_id);
    expect(new Set(ids).size).toBe(ids.length);
  });

  it('leaves a credit to spend, so a booster can be opened at the start of the demo', () => {
    expect(firstState.user.pack_credit).toBeGreaterThan(0);
  });
});

describe('running it twice', () => {
  it('does not fail on the unique keys of collection and showcase_slot', () => {
    // The purge is what this proves: without it, the second seedDemo() above
    // would have thrown in beforeAll on (user_id, hamster_id).
    expect(second.distinct_cards).toBe(first.distinct_cards);
  });

  it('reuses the same account rather than creating a second one', async () => {
    expect(second.user_id).toBe(first.user_id);
    const rows = await db
      .selectFrom('user')
      .select('id')
      .where('email', '=', DEMO_EMAIL)
      .execute();
    expect(rows).toHaveLength(1);
  });

  it('leaves exactly the same state, down to first_obtained_at', () => {
    expect(secondState.collection).toEqual(firstState.collection);
    expect(secondState.slots).toEqual(firstState.slots);
  });

  it('keeps the stored hash instead of re-hashing the same password', () => {
    // argon2 salts, so a hash computed twice differs. Re-hashing on every run
    // would make the user row change for no reason.
    expect(secondState.user.password_hash).toBe(firstState.user.password_hash);
  });

  it('draws the same cards, which is what keeps the 8.3 screenshots valid', () => {
    expect(second.showcase.map((s) => s.hamster_id)).toEqual(
      first.showcase.map((s) => s.hamster_id),
    );
  });
});

describe('the account the grader actually logs into', () => {
  it('stores an argon2 hash, not the plaintext password', () => {
    expect(firstState.user.password_hash.startsWith('$argon2')).toBe(true);
    expect(firstState.user.password_hash).not.toContain(DEMO_PASSWORD);
  });

  it('accepts the documented credentials on POST /auth/login', async () => {
    const res = await app.request('/auth/login', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ email: DEMO_EMAIL, password: DEMO_PASSWORD }),
    });
    expect(res.status).toBe(200);
    const { token } = (await res.json()) as { token: string };
    expect(token).toBeTruthy();
  });

  it('shows the seeded progress on GET /me with that token', async () => {
    const login = await app.request('/auth/login', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ email: DEMO_EMAIL, password: DEMO_PASSWORD }),
    });
    const { token } = (await login.json()) as { token: string };

    const res = await app.request('/me', { headers: { authorization: `Bearer ${token}` } });
    expect(res.status).toBe(200);
    const body = (await res.json()) as {
      pseudo: string;
      pack_credit: number;
      completion: { percent: number };
    };
    expect(body.pseudo).toBe(DEMO_PSEUDO);
    expect(body.pack_credit).toBeGreaterThan(0);
    expect(body.completion.percent).toBeGreaterThanOrEqual(78);
    expect(body.completion.percent).toBeLessThanOrEqual(82);
  });

  it('has a public profile at GET /users/demo, with no token', async () => {
    const res = await app.request(`/users/${DEMO_PSEUDO}`);
    expect(res.status).toBe(200);
    const body = (await res.json()) as { pseudo: string; showcase: { score: number } };
    expect(body.pseudo).toBe(DEMO_PSEUDO);
    expect(body.showcase.score).toBe(first.showcase_score);
  });

  it('agrees with getCompletion, the API’s own computation', async () => {
    const completion = await getCompletion(db, first.user_id);
    expect(completion).toEqual(first.completion);
  });
});
