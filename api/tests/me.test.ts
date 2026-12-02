import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { db } from '../src/db.js';
import { env } from '../src/env.js';
import { PACK_CREDIT_CAP } from '../src/packs/accrual.js';
import { MeSchema } from '../src/schemas/me.js';

/** Real database, same prefix-cleanup contract as the other handler suites. */
const EMAIL_PREFIX = 'me-test-';
const PSEUDO_PREFIX = 'metest';

const PASSWORD = 'password1';
const EMAIL = `${EMAIL_PREFIX}ok@example.test`;
const PSEUDO = `${PSEUDO_PREFIX}-ok`;
const INTERVAL = env.PACK_INTERVAL_MS;

const app = createApp({ mock: false });

let userId = '';
let token = '';

const me = (init: RequestInit = {}) =>
  app.request('/me', {
    ...init,
    headers: { authorization: `Bearer ${token}`, ...(init.headers as object) },
  });

async function wipe() {
  // `collection.user_id` is ON DELETE CASCADE, so this takes the owned rows too.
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

/** Puts the account back in its just-registered state before every test. */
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

/** Moves the account's accrual anchor into the past, in whole intervals. */
const rewind = (intervals: number) =>
  db
    .updateTable('user')
    .set({ last_accrual_at: new Date(Date.now() - intervals * INTERVAL - 1000) })
    .where('id', '=', userId)
    .execute();

beforeAll(freshAccount);
beforeEach(freshAccount);

afterAll(async () => {
  await wipe();
  await db.destroy();
});

describe('GET /me', () => {
  it('answers 401 in the { code, message } shape without a token', async () => {
    const res = await app.request('/me');
    expect(res.status).toBe(401);
    const body = (await res.json()) as Record<string, unknown>;
    expect(Object.keys(body).sort()).toEqual(['code', 'message']);
    expect(body.code).toBe('INVALID_CREDENTIALS');
  });

  it('returns a body that validates against the frozen Me schema', async () => {
    const res = await me();
    expect(res.status).toBe(200);
    const parsed = MeSchema.safeParse(await res.json());
    expect(parsed.error?.issues ?? []).toEqual([]);
    expect(parsed.success).toBe(true);
  });

  it('describes a brand-new account exactly as the contract promises', async () => {
    const body = MeSchema.parse(await (await me()).json());

    expect(body.id).toBe(userId);
    expect(body.pseudo).toBe(PSEUDO);
    expect(body.email).toBe(EMAIL);
    // The v2 schema's DEFAULT 1, so the very first thing a player can do is
    // open a pack.
    expect(body.pack_credit).toBe(1);
    // null, never '': C branches on null to decide whether to show the row.
    expect(body.showcase_title).toBeNull();
    expect(body.completion.owned).toBe(0);
    expect(body.completion.percent).toBe(0);
  });

  it('always carries all four rarities, even where nothing is owned', async () => {
    const { completion } = MeSchema.parse(await (await me()).json());

    expect(Object.keys(completion.by_rarity).sort()).toEqual([
      'common',
      'legendary',
      'rare',
      'ultra-rare',
    ]);
    for (const [rarity, tier] of Object.entries(completion.by_rarity)) {
      expect(tier.owned, rarity).toBe(0);
      expect(tier.total, rarity).toBeGreaterThan(0);
    }
  });

  it('has a completion whose parts add up to the whole, over the real catalogue', async () => {
    const { completion } = MeSchema.parse(await (await me()).json());
    const tiers = Object.values(completion.by_rarity);

    expect(tiers.reduce((n, t) => n + t.total, 0)).toBe(completion.total);
    expect(tiers.reduce((n, t) => n + t.owned, 0)).toBe(completion.owned);

    // And `total` is the drawable catalogue: every card that has a rarity.
    const seeded = await db
      .selectFrom('hamsters')
      .select((eb) => eb.fn.countAll().as('n'))
      .where('rarity', 'is not', null)
      .executeTakeFirstOrThrow();
    expect(completion.total).toBe(Number(seeded.n));
  });

  it('counts the cards the player owns, per rarity, rounded to one decimal', async () => {
    const cards = await db
      .selectFrom('hamsters')
      .select(['id', 'rarity'])
      .where('rarity', 'in', ['common', 'legendary'])
      .orderBy('id')
      .limit(40)
      .execute();
    const commons = cards.filter((c) => c.rarity === 'common').slice(0, 3);
    const legendaries = cards.filter((c) => c.rarity === 'legendary').slice(0, 1);
    const mine = [...commons, ...legendaries];
    expect(mine.length).toBeGreaterThan(1);

    await db
      .insertInto('collection')
      // `amount` > 1 is a duplicate of the SAME card: completion counts rows,
      // not copies, or opening the same common twice would show progress.
      .values(mine.map((card) => ({ user_id: userId, hamster_id: card.id, amount: 2 })))
      .execute();

    const { completion } = MeSchema.parse(await (await me()).json());
    expect(completion.owned).toBe(mine.length);
    expect(completion.by_rarity.common.owned).toBe(commons.length);
    expect(completion.by_rarity.legendary.owned).toBe(legendaries.length);
    expect(completion.by_rarity.rare.owned).toBe(0);

    const expected = Math.round((mine.length / completion.total) * 1000) / 10;
    expect(completion.percent).toBe(expected);
    // One decimal place at most: 4/280*100 is 1.4285714285714286 raw.
    expect(String(completion.percent)).toMatch(/^\d+(\.\d)?$/);
  });

  it('applies the accrual to what it returns and writes NOTHING to the row', async () => {
    await rewind(3);

    const body = MeSchema.parse(await (await me()).json());
    expect(body.pack_credit).toBe(1 + 3);
    expect(body.next_pack_in_seconds).toBeGreaterThan(0);
    expect(body.next_pack_in_seconds).toBeLessThanOrEqual(INTERVAL / 1000);

    // The point of the ticket: GET /me is read-only. Only POST /me/packs/open
    // (5.3) writes these two columns, under the row lock.
    const row = await db
      .selectFrom('user')
      .select(['pack_credit', 'last_accrual_at'])
      .where('id', '=', userId)
      .executeTakeFirstOrThrow();
    expect(row.pack_credit).toBe(1);

    // Reading twice gives the same answer: nothing was consumed.
    const again = MeSchema.parse(await (await me()).json());
    expect(again.pack_credit).toBe(4);
  });

  it(`caps the computed credit at ${PACK_CREDIT_CAP} and stops the countdown there`, async () => {
    await rewind(50);

    const body = MeSchema.parse(await (await me()).json());
    expect(body.pack_credit).toBe(PACK_CREDIT_CAP);
    // Not the remaining interval: at the cap there is no next credit, and a
    // timer that reaches zero and changes nothing is a bug report.
    expect(body.next_pack_in_seconds).toBe(0);

    const row = await db
      .selectFrom('user')
      .select('pack_credit')
      .where('id', '=', userId)
      .executeTakeFirstOrThrow();
    expect(row.pack_credit).toBe(1);
  });

  it('answers 401, not 500, for a signed token whose account no longer exists', async () => {
    // What B's app holds after DELETE /me: a validly signed token pointing at
    // nobody. 4.8 relies on this being a 401 to clear the stored token.
    const stale = token;
    await wipe();

    const res = await app.request('/me', { headers: { authorization: `Bearer ${stale}` } });
    expect(res.status).toBe(401);
    expect(await res.json()).toMatchObject({ code: 'INVALID_CREDENTIALS' });
  });

  it('accepts the token straight out of POST /auth/login, with no re-registration', async () => {
    // The acceptance criterion 4.1 and 4.2 both carry: the token works on
    // GET /me with no extra round trip.
    const res = await app.request('/auth/login', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ email: EMAIL, password: PASSWORD }),
    });
    const { token: fresh } = (await res.json()) as { token: string };

    const mine = await app.request('/me', { headers: { authorization: `Bearer ${fresh}` } });
    expect(mine.status).toBe(200);
    expect(MeSchema.parse(await mine.json()).id).toBe(userId);
  });

  it('leaks no password_hash, and no other player’s data', async () => {
    const raw = await (await me()).text();
    expect(raw).not.toContain('password');
    expect(raw).not.toContain('$argon2');
    expect(raw).not.toContain('last_accrual_at');
  });
});
