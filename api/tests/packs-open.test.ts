import { readFileSync } from 'node:fs';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { db } from '../src/db.js';
import { env } from '../src/env.js';
import { PACK_CREDIT_CAP } from '../src/packs/accrual.js';
import { openPack } from '../src/packs/open-pack.js';
import { PackOpeningSchema } from '../src/schemas/catalogue.js';

/** Real database, same prefix-cleanup contract as the other handler suites. */
const EMAIL_PREFIX = 'pack-test-';
const PSEUDO_PREFIX = 'packtest';

const PASSWORD = 'password1';
const EMAIL = `${EMAIL_PREFIX}ok@example.test`;
const PSEUDO = `${PSEUDO_PREFIX}-ok`;
const INTERVAL = env.PACK_INTERVAL_MS;

const app = createApp({ mock: false });

let userId = '';
let token = '';

const open = () =>
  app.request('/me/packs/open', {
    method: 'POST',
    headers: { authorization: `Bearer ${token}` },
  });

async function wipe() {
  // `collection`, `pack_opening` and `showcase_slot` all cascade from "user",
  // and `pack_opening_card` cascades from `pack_opening`.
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

async function freshAccount() {
  await wipe();
  const res = await app.request('/auth/register', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ email: EMAIL, pseudo: PSEUDO, password: PASSWORD }),
  });
  expect(res.status).toBe(201);
  const body = (await res.json()) as { token: string; user: { id: string } };
  userId = body.user.id;
  token = body.token;
}

/** Sets the stock and freezes the anchor at `now`, so nothing accrues mid-test. */
const setCredit = (credit: number) =>
  db
    .updateTable('user')
    .set({ pack_credit: credit, last_accrual_at: new Date() })
    .where('id', '=', userId)
    .execute();

const userRow = () =>
  db
    .selectFrom('user')
    .select(['pack_credit', 'last_accrual_at'])
    .where('id', '=', userId)
    .executeTakeFirstOrThrow();

const counts = async () => ({
  collection: await rows('collection'),
  openings: await rows('pack_opening'),
  openingCards: await db
    .selectFrom('pack_opening_card')
    .innerJoin('pack_opening', 'pack_opening.id', 'pack_opening_card.pack_opening_id')
    .select((eb) => eb.fn.countAll<string>().as('n'))
    .where('pack_opening.user_id', '=', userId)
    .executeTakeFirstOrThrow()
    .then((r) => Number(r.n)),
});

async function rows(table: 'collection' | 'pack_opening'): Promise<number> {
  const r = await db
    .selectFrom(table)
    .select((eb) => eb.fn.countAll<string>().as('n'))
    .where('user_id', '=', userId)
    .executeTakeFirstOrThrow();
  return Number(r.n);
}

/** rng = 0 always picks the first card of each pool, so duplicates are certain. */
const ZERO = () => 0;

beforeAll(freshAccount);
beforeEach(freshAccount);

afterAll(async () => {
  await wipe();
  await db.destroy();
});

describe('POST /me/packs/open', () => {
  it('spends the single starting credit and returns 5 cards', async () => {
    // A fresh account has pack_credit DEFAULT 1 — deliberate, so the very first
    // thing a player can do is open a pack.
    const res = await open();
    expect(res.status).toBe(200);

    const body = PackOpeningSchema.parse(await res.json());
    expect(body.cards).toHaveLength(5);
    expect(body.pack_credit_left).toBe(0);
    expect(body.next_pack_in_seconds).toBeGreaterThan(0);
    expect(body.cards[4]!.hamster.rarity).not.toBe('common');
  });

  it('answers 409 NO_PACK_AVAILABLE on the second call, immediately', async () => {
    expect((await open()).status).toBe(200);

    const res = await open();
    expect(res.status).toBe(409);
    expect(await res.json()).toMatchObject({ code: 'NO_PACK_AVAILABLE' });
  });

  it('locks the user row with FOR UPDATE', async () => {
    // The behavioural proof is the concurrency test of 5.5; what this one
    // guards is that the lock does not get quietly dropped in a refactor,
    // because without it two parallel openings both succeed on one credit and
    // READ COMMITTED reports no error at all.
    const source = readFileSync(new URL('../src/packs/open-pack.ts', import.meta.url), 'utf8');
    expect(source).toContain('.forUpdate()');

    const compiled = db
      .selectFrom('user')
      .select(['pack_credit', 'last_accrual_at'])
      .where('id', '=', userId)
      .forUpdate()
      .compile();
    expect(compiled.sql.toLowerCase()).toContain('for update');
  });

  it('writes absolutely nothing on a 409', async () => {
    await setCredit(0);
    const before = await userRow();

    expect((await open()).status).toBe(409);

    expect(await userRow()).toEqual(before);
    expect(await counts()).toEqual({ collection: 0, openings: 0, openingCards: 0 });
  });

  it('bumps an owned card instead of duplicating it, and keeps first_obtained_at', async () => {
    // rng = 0 draws the first common four times over, so the collision with the
    // pre-seeded row is certain rather than hoped for.
    const card = await db
      .selectFrom('hamsters')
      .select('id')
      .where('rarity', '=', 'common')
      .orderBy('id')
      .limit(1)
      .executeTakeFirstOrThrow();

    const obtained = new Date('2026-11-01T10:20:30.123456Z');
    await db
      .insertInto('collection')
      .values({ user_id: userId, hamster_id: card.id, amount: 5, first_obtained_at: obtained })
      .execute();

    const body = await openPack(userId, ZERO);

    const row = await db
      .selectFrom('collection')
      .select(['amount', 'first_obtained_at'])
      .where('user_id', '=', userId)
      .where('hamster_id', '=', card.id)
      .executeTakeFirstOrThrow();

    // Four commons, all the same card: 5 -> 9, never a second row.
    expect(row.amount).toBe(9);
    expect(new Date(row.first_obtained_at as Date).getTime()).toBe(obtained.getTime());

    const drawnTimes = body.cards.filter((c) => c.hamster.id === card.id).length;
    expect(drawnTimes).toBe(4);
    expect(body.cards.filter((c) => c.hamster.id === card.id).every((c) => !c.was_new)).toBe(true);
  });

  it('reports was_new only the first time, even for a duplicate inside one pack', async () => {
    const body = await openPack(userId, ZERO);

    const first = body.cards[0]!;
    expect(first.was_new).toBe(true);
    // Cards 2-4 are the same hamster: new once, then not. A "do I own this?"
    // SELECT taken before the upserts would have said new four times.
    expect(body.cards.slice(1, 4).every((c) => c.hamster.id === first.hamster.id)).toBe(true);
    expect(body.cards.slice(1, 4).map((c) => c.was_new)).toEqual([false, false, false]);

    const row = await db
      .selectFrom('collection')
      .select('amount')
      .where('user_id', '=', userId)
      .where('hamster_id', '=', first.hamster.id)
      .executeTakeFirstOrThrow();
    expect(row.amount).toBe(4);
  });

  it('restarts the timer that the cap had frozen', async () => {
    await setCredit(PACK_CREDIT_CAP);

    const body = PackOpeningSchema.parse(await (await open()).json());
    expect(body.pack_credit_left).toBe(PACK_CREDIT_CAP - 1);
    // Frozen at 0 while full; a balance at 9 counts down again, from a whole
    // interval since the anchor was reset to now at the cap.
    expect(body.next_pack_in_seconds).toBeGreaterThan(0);
    expect(body.next_pack_in_seconds).toBeLessThanOrEqual(INTERVAL / 1000);
  });

  it('banks the leftover time instead of resetting the anchor', async () => {
    // 2.5 intervals in the past with 0 stored: 2 credits earned, half an
    // interval already banked towards the third.
    const anchor = new Date(Date.now() - INTERVAL * 2.5);
    await db
      .updateTable('user')
      .set({ pack_credit: 0, last_accrual_at: anchor })
      .where('id', '=', userId)
      .execute();

    const body = PackOpeningSchema.parse(await (await open()).json());
    expect(body.pack_credit_left).toBe(1);

    // The anchor moved by 2 whole intervals, NOT to now: the half interval is
    // still banked, so the countdown is about half an interval, not a full one.
    const after = await userRow();
    expect(new Date(after.last_accrual_at as Date).getTime()).toBeCloseTo(
      anchor.getTime() + INTERVAL * 2,
      -2,
    );
    expect(body.next_pack_in_seconds).toBeLessThan(INTERVAL / 1000);
  });

  it('rolls everything back when it fails after the decrement', async () => {
    const before = await userRow();

    // An rng that throws injects the fault inside the transaction, after the
    // UPDATE that spent the credit and before the inserts.
    await expect(
      openPack(userId, () => {
        throw new Error('fault injection');
      }),
    ).rejects.toThrow('fault injection');

    expect(await userRow()).toEqual(before);
    expect(await counts()).toEqual({ collection: 0, openings: 0, openingCards: 0 });
  });

  it('needs a token', async () => {
    const res = await app.request('/me/packs/open', { method: 'POST' });
    expect(res.status).toBe(401);
  });
});
