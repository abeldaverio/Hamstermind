import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { db } from '../src/db.js';
import { PublicProfileSchema, ShowcaseSchema } from '../src/schemas/showcase.js';

/**
 * `GET /users/{pseudo}` (7.3) — the only public endpoint with a path parameter.
 *
 * Every request here is made with **no headers at all**. That is the point: a
 * middleware allowlist that stops matching this route makes it answer 401, and
 * the bug is invisible from the Android app, which always sends its token.
 */
const EMAIL_PREFIX = 'pub-test-';
const PSEUDO_PREFIX = 'pubtest';

const PSEUDO = `${PSEUDO_PREFIX}-gauthier`;
const PASSWORD = 'password1';

const app = createApp({ mock: false });

let userId = '';
let token = '';
let cardIds: string[] = [];

/** No Authorization header, no content-type, nothing. */
const profile = (pseudo: string) => app.request(`/users/${pseudo}`);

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

beforeAll(async () => {
  const rows = await db
    .selectFrom('hamsters')
    .select('id')
    .where('rarity', 'is not', null)
    .orderBy('id')
    .limit(120)
    .execute();
  cardIds = rows.map((row) => row.id);
});

beforeEach(async () => {
  await wipe();
  const res = await app.request('/auth/register', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({
      email: `${EMAIL_PREFIX}ok@example.test`,
      pseudo: PSEUDO,
      password: PASSWORD,
    }),
  });
  expect(res.status).toBe(201);
  const body = (await res.json()) as { token: string; user: { id: string } };
  userId = body.user.id;
  token = body.token;
});

afterAll(async () => {
  await wipe();
  await db.destroy();
});

const own = (count: number) =>
  db
    .insertInto('collection')
    .values(
      cardIds.slice(0, count).map((hamster_id) => ({ user_id: userId, hamster_id, amount: 1 })),
    )
    .execute();

describe('GET /users/{pseudo}', () => {
  it('answers 200 with no Authorization header at all', async () => {
    const res = await profile(PSEUDO);
    expect(res.status).toBe(200);
    PublicProfileSchema.parse(await res.json());
  });

  it('publishes exactly four keys, and the showcase exactly three', async () => {
    const body = (await (await profile(PSEUDO)).json()) as Record<string, unknown>;
    expect(Object.keys(body).sort()).toEqual(
      ['completion_percent', 'created_at', 'pseudo', 'showcase'].sort(),
    );
    expect(Object.keys(body.showcase as object).sort()).toEqual(['score', 'slots', 'title'].sort());
  });

  it('LEAKS NOTHING from the user row', async () => {
    /**
     * The real point of this ticket. The route is public and starts from a
     * table holding `email` and `password_hash`; one `select *` and every
     * player's email is scrapable by anyone who knows a pseudo.
     *
     * Asserted on the raw serialised text, not on parsed keys, so a nested
     * field would be caught too.
     */
    const raw = await (await profile(PSEUDO)).text();
    for (const forbidden of [
      'email',
      'password',
      'password_hash',
      'pack_credit',
      'last_accrual_at',
      'showcase_title',
      PASSWORD,
    ]) {
      expect(raw, forbidden).not.toContain(forbidden);
    }
    // The id is not published either: nothing outside identifies a player but
    // their pseudo.
    expect(raw).not.toContain(userId);
  });

  it('serves a player with no showcase, rather than 404ing or 500ing', async () => {
    const body = PublicProfileSchema.parse(await (await profile(PSEUDO)).json());
    expect(body.showcase.slots).toEqual([]);
    expect(body.showcase.score).toBe(0);
    expect(body.showcase.title).toBeNull();
    expect(body.completion_percent).toBe(0);
  });

  it('404s an unknown pseudo', async () => {
    const res = await profile(`${PSEUDO_PREFIX}-nobody`);
    expect(res.status).toBe(404);
    expect(await res.json()).toMatchObject({ code: 'NOT_FOUND' });
  });

  it('finds the player whatever the casing of the link', async () => {
    // Pseudos are stored lowercase, so the lookup normalises too. Without it a
    // profile link typed with a capital 404s on an account that exists.
    const res = await profile(PSEUDO.toUpperCase());
    expect(res.status).toBe(200);
    expect(((await res.json()) as { pseudo: string }).pseudo).toBe(PSEUDO);
  });

  it('422s a pseudo the system could never have stored', async () => {
    // Same PseudoSchema as registration, so a 404 always means "no such
    // player" and never "that pseudo was never storable".
    for (const bad of ['ab', 'a'.repeat(25), 'has%20space']) {
      const res = await profile(bad);
      expect(res.status, bad).toBe(422);
      expect(await res.json(), bad).toMatchObject({ code: 'VALIDATION_ERROR' });
    }
  });

  it('reports the same completion as GET /me, to one decimal', async () => {
    await own(120);

    const body = PublicProfileSchema.parse(await (await profile(PSEUDO)).json());
    // 120 of 280. The ticket says 41.7, which is 120/288 — 288 is the number of
    // Instagram posts, the catalogue holds 280.
    expect(body.completion_percent).toBe(42.9);

    const mine = (await (
      await app.request('/me', { headers: { authorization: `Bearer ${token}` } })
    ).json()) as { completion: { percent: number } };
    // One implementation, so the public page and the owner's own profile can
    // never show two different percentages.
    expect(body.completion_percent).toBe(mine.completion.percent);
  });

  it('returns the very showcase that PUT /me/showcase returned', async () => {
    await own(10);

    const put = await app.request('/me/showcase', {
      method: 'PUT',
      headers: { authorization: `Bearer ${token}`, 'content-type': 'application/json' },
      body: JSON.stringify({
        title: 'Public showcase',
        slots: [
          { position: 2, hamster_id: cardIds[0]! },
          { position: 7, hamster_id: cardIds[1]! },
        ],
      }),
    });
    expect(put.status).toBe(200);
    const saved = ShowcaseSchema.parse(await put.json());

    const body = PublicProfileSchema.parse(await (await profile(PSEUDO)).json());
    // Byte-for-byte the same object: same slots, same order, same score.
    expect(body.showcase).toEqual(saved);
    expect(body.showcase.slots.map((slot) => slot.position)).toEqual([2, 7]);
    expect(body.showcase.title).toBe('Public showcase');
  });

  it('carries created_at as ISO 8601 UTC', async () => {
    const body = PublicProfileSchema.parse(await (await profile(PSEUDO)).json());
    expect(body.created_at).toMatch(/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d+)?Z$/);

    const row = await db
      .selectFrom('user')
      .select('created_at')
      .where('id', '=', userId)
      .executeTakeFirstOrThrow();
    expect(body.created_at).toBe(new Date(row.created_at as Date).toISOString());
  });

  it('is declared public in the document, with no security requirement', async () => {
    const spec = (await (await app.request('/openapi.json')).json()) as {
      paths: Record<string, Record<string, { security?: unknown }>>;
    };
    expect(spec.paths['/users/{pseudo}']!.get!.security).toBeUndefined();
  });

  it('ignores a token if one is sent anyway', async () => {
    // B's interceptor attaches the header to every call; a public route must
    // not care either way.
    const res = await app.request(`/users/${PSEUDO}`, {
      headers: { authorization: `Bearer ${token}` },
    });
    expect(res.status).toBe(200);

    const garbage = await app.request(`/users/${PSEUDO}`, {
      headers: { authorization: 'Bearer not-a-token' },
    });
    expect(garbage.status).toBe(200);
  });
});
