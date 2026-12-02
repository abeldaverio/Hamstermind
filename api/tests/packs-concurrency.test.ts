import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { db, pool } from '../src/db.js';
import { ApiError } from '../src/errors.js';
import { openPack } from '../src/packs/open-pack.js';

/**
 * The double-tap (5.5). This is the one bug in the epic that cannot be found by
 * hand: a transaction without a row lock behaves perfectly under manual use and
 * hands out two boosters for one credit the moment two requests overlap.
 *
 * WHY THIS FILE EXISTS, and how to see it earn its keep: delete the
 * `.forUpdate()` in `src/packs/open-pack.ts` and run it. Both openings succeed,
 * `pack_credit` lands on 0 after being decremented twice, `pack_opening` holds
 * 2 rows and the collection holds 10 cards — and PostgreSQL reports no error at
 * all, because READ COMMITTED does not serialise them. Verified by hand on
 * 2026-12-02, with the `.forUpdate()` deleted: 20 iterations out of 20 gave
 * `success=2 codes= credit=0 openings=2 cards=10` instead of
 * `success=1 codes=NO_PACK_AVAILABLE credit=0 openings=1 cards=5`.
 *
 * It needs the real database: the lock is a PostgreSQL behaviour, so a mock or
 * SQLite proves nothing. It also needs a pool of at least 2 connections, or the
 * pool itself serialises the two calls and the test passes WITHOUT the lock —
 * a false negative, the worst outcome of the three. Hence the assertion below.
 */
const EMAIL_PREFIX = 'conc-test-';
const PSEUDO_PREFIX = 'conctest';

const PASSWORD = 'password1';
const EMAIL = `${EMAIL_PREFIX}ok@example.test`;
const PSEUDO = `${PSEUDO_PREFIX}-ok`;
const ITERATIONS = 20;

const app = createApp({ mock: false });

let userId = '';

async function wipe() {
  await db
    .deleteFrom('user')
    .where((eb) =>
      eb.or([
        eb('email', 'like', `${EMAIL_PREFIX}%`),
        eb('pseudo', 'like', `${PSEUDO_PREFIX}%`),
      ]),
    )
    .execute();
}

/**
 * A brand-new account for every iteration: credit accumulated from a previous
 * round would let both openings legitimately succeed and the counters would
 * stop meaning anything.
 */
async function accountWithOneCredit(): Promise<void> {
  await wipe();
  const res = await app.request('/auth/register', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ email: EMAIL, pseudo: PSEUDO, password: PASSWORD }),
  });
  expect(res.status).toBe(201);
  userId = ((await res.json()) as { user: { id: string } }).user.id;

  await db
    .updateTable('user')
    .set({ pack_credit: 1, last_accrual_at: new Date() })
    .where('id', '=', userId)
    .execute();
}

const count = async (table: 'pack_opening' | 'collection'): Promise<number> => {
  const row = await db
    .selectFrom(table)
    .select((eb) => eb.fn.countAll<string>().as('n'))
    .where('user_id', '=', userId)
    .executeTakeFirstOrThrow();
  return Number(row.n);
};

const ownedCards = async (): Promise<number> => {
  const row = await db
    .selectFrom('collection')
    .select((eb) => eb.fn.sum<string>('amount').as('total'))
    .where('user_id', '=', userId)
    .executeTakeFirstOrThrow();
  return Number(row.total ?? 0);
};

beforeAll(wipe);

afterAll(async () => {
  await wipe();
  await db.destroy();
});

describe('two openings at once, one credit', () => {
  it('has a pool big enough for the test to mean anything', () => {
    // With max: 1 the two transactions queue behind one connection and the test
    // passes even with the lock removed.
    expect(pool.options.max ?? 0).toBeGreaterThanOrEqual(2);
  });

  it(`gives 1 success and 1 NO_PACK_AVAILABLE, ${ITERATIONS} times out of ${ITERATIONS}`, async () => {
    const outcomes: string[] = [];

    for (let i = 0; i < ITERATIONS; i++) {
      await accountWithOneCredit();

      // allSettled, not all: `Promise.all` rejects on the first failure and
      // throws the other result away, which is exactly the one being counted.
      const settled = await Promise.allSettled([openPack(userId), openPack(userId)]);

      const fulfilled = settled.filter((r) => r.status === 'fulfilled');
      const rejected = settled.filter(
        (r): r is PromiseRejectedResult => r.status === 'rejected',
      );

      const codes = rejected.map((r) =>
        r.reason instanceof ApiError ? r.reason.code : `UNEXPECTED: ${String(r.reason)}`,
      );

      const [credit, openings, cards] = await Promise.all([
        db
          .selectFrom('user')
          .select('pack_credit')
          .where('id', '=', userId)
          .executeTakeFirstOrThrow(),
        count('pack_opening'),
        ownedCards(),
      ]);

      outcomes.push(
        [
          `success=${fulfilled.length}`,
          `codes=${codes.join(',')}`,
          `credit=${credit.pack_credit}`,
          `openings=${openings}`,
          `cards=${cards}`,
        ].join(' '),
      );
    }

    // One assertion over the 20 iterations: a single wrong line names itself.
    const expected = 'success=1 codes=NO_PACK_AVAILABLE credit=0 openings=1 cards=5';
    expect(outcomes).toEqual(Array.from({ length: ITERATIONS }, () => expected));
  }, 60_000);
});
