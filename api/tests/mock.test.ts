import { jwtVerify } from 'jose';
import { beforeEach, describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { signToken } from '../src/auth/token.js';
import { ErrorSchema } from '../src/errors.js';
import { resetMockState } from '../src/mock/handlers.js';
import { MOCK_COMPLETION, MOCK_HAMSTERS, MOCK_TOTAL_CARDS, MOCK_USER } from '../src/mock/fixtures.js';
import {
  CollectionSchema,
  HamsterListSchema,
  PackOpeningSchema,
} from '../src/schemas/catalogue.js';
import { HamsterSchema } from '../src/schemas/hamster.js';
import { MeSchema } from '../src/schemas/me.js';
import { PublicProfileSchema, ShowcaseSchema } from '../src/schemas/showcase.js';
import { AuthResponseSchema } from '../src/schemas/user.js';

/**
 * The mock sits behind the real JWT middleware of 3.6, so every request carries
 * a token — exactly what B's interceptor does. Public routes ignore the header.
 */
const TOKEN = await signToken({ id: MOCK_USER.id, pseudo: MOCK_USER.pseudo });

const authed = (init: RequestInit = {}): RequestInit => ({
  ...init,
  headers: {
    ...(init.headers as Record<string, string> | undefined),
    authorization: `Bearer ${TOKEN}`,
  },
});

const app = () => {
  const a = createApp({ mock: true });
  return { request: (path: string, init: RequestInit = {}) => a.request(path, authed(init)) };
};

const json = (body: unknown) => ({
  method: 'POST',
  headers: { 'content-type': 'application/json' },
  body: JSON.stringify(body),
});

beforeEach(() => resetMockState());

describe('the mock', () => {
  it('returns a schema-compliant response on all 12 endpoints', async () => {
    const a = app();
    type Checkable = { safeParse: (v: unknown) => { success: boolean } };
    const ok = async (path: string, init: RequestInit, schema: Checkable, expected = 200) => {
      const res = await a.request(path, init);
      expect(res.status, `${init.method ?? 'GET'} ${path}`).toBe(expected);
      if (expected === 204) return;
      expect(schema.safeParse(await res.json()).success, `schema of ${path}`).toBe(true);
    };

    await ok('/auth/register', json({ email: 'new@b.com', pseudo: 'newbie', password: 'password' }), AuthResponseSchema, 201);
    await ok('/auth/login', json({ email: 'a@b.com', password: 'password' }), AuthResponseSchema);
    await ok('/me', {}, MeSchema);
    await ok('/me', { ...json({ pseudo: 'renamed' }), method: 'PATCH' }, MeSchema);
    await ok('/me', { ...json({ password: 'password' }), method: 'DELETE' }, MeSchema, 204);
    await ok('/hamsters', {}, HamsterListSchema);
    await ok(`/hamsters/${MOCK_HAMSTERS[0]!.id}`, {}, HamsterSchema);
    await ok('/me/collection', {}, CollectionSchema);
    await ok('/me/packs/open', { method: 'POST' }, PackOpeningSchema);
    await ok('/me/showcase', {
      ...json({ title: 'x', slots: [{ position: 1, hamster_id: MOCK_HAMSTERS[0]!.id }] }),
      method: 'PUT',
    }, ShowcaseSchema);
    await ok('/me/showcase/1', { method: 'DELETE' }, ShowcaseSchema, 204);
    await ok('/users/gauthier', {}, PublicProfileSchema);
  });

  it('returns a really signed JWT, verifiable with JWT_SECRET', async () => {
    const res = await app().request('/auth/login', json({ email: 'a@b.com', password: 'password' }));
    const { token } = (await res.json()) as { token: string };
    const secret = new TextEncoder().encode(process.env.JWT_SECRET);
    const { payload } = await jwtVerify(token, secret);
    expect(payload.sub).toBeTypeOf('string');
    expect(payload.exp).toBeTypeOf('number');
  });

  it('triggers EMAIL_TAKEN and PSEUDO_TAKEN on the documented values', async () => {
    const a = app();
    const r1 = await a.request('/auth/register', json({ email: 'taken@example.com', pseudo: 'x1y', password: 'password' }));
    expect(r1.status).toBe(409);
    expect(await r1.json()).toMatchObject({ code: 'EMAIL_TAKEN' });

    const r2 = await a.request('/auth/register', json({ email: 'free@b.com', pseudo: 'taken', password: 'password' }));
    expect(r2.status).toBe(409);
    expect(await r2.json()).toMatchObject({ code: 'PSEUDO_TAKEN' });
  });

  it('rejects any password other than "password" with INVALID_CREDENTIALS', async () => {
    const res = await app().request('/auth/login', json({ email: 'a@b.com', password: 'nope' }));
    expect(res.status).toBe(401);
    expect(await res.json()).toMatchObject({ code: 'INVALID_CREDENTIALS' });
  });

  it('gives 4 openings then NO_PACK_AVAILABLE on the fifth', async () => {
    const a = app();
    const statuses: number[] = [];
    for (let i = 0; i < 5; i++) {
      statuses.push((await a.request('/me/packs/open', { method: 'POST' })).status);
    }
    expect(statuses).toEqual([200, 200, 200, 200, 409]);

    const last = await a.request('/me/packs/open', { method: 'POST' });
    expect(await last.json()).toMatchObject({ code: 'NO_PACK_AVAILABLE' });
  });

  it('draws exactly 5 cards with at least one already-owned', async () => {
    const res = await app().request('/me/packs/open', { method: 'POST' });
    const body = PackOpeningSchema.parse(await res.json());
    expect(body.cards).toHaveLength(5);
    expect(body.cards.some((c) => c.was_new === false)).toBe(true);
    expect(body.cards.some((c) => c.was_new === true)).toBe(true);
  });

  it('triggers the three showcase errors', async () => {
    const a = app();
    const id = MOCK_HAMSTERS[0]!.id;
    const other = MOCK_HAMSTERS[1]!.id;

    const dupPos = await a.request('/me/showcase', {
      ...json({ title: null, slots: [{ position: 3, hamster_id: id }, { position: 3, hamster_id: other }] }),
      method: 'PUT',
    });
    expect(dupPos.status).toBe(422);
    expect(await dupPos.json()).toMatchObject({ code: 'DUPLICATE_POSITION' });

    const dupCard = await a.request('/me/showcase', {
      ...json({ title: null, slots: [{ position: 1, hamster_id: id }, { position: 2, hamster_id: id }] }),
      method: 'PUT',
    });
    expect(dupCard.status).toBe(422);
    expect(await dupCard.json()).toMatchObject({ code: 'DUPLICATE_CARD' });

    const notOwned = await a.request('/me/showcase', {
      ...json({ title: null, slots: [{ position: 1, hamster_id: '00000000-0000-4000-8000-000000000000' }] }),
      method: 'PUT',
    });
    expect(notOwned.status).toBe(422);
    expect(await notOwned.json()).toMatchObject({ code: 'CARD_NOT_OWNED' });
  });

  it('404s an unknown pseudo, card and empty slot in the standard shape', async () => {
    const a = app();
    for (const [path, init] of [
      ['/users/nobody', {}],
      ['/hamsters/00000000-0000-4000-8000-000000000000', {}],
      ['/me/showcase/7', { method: 'DELETE' }],
    ] as [string, RequestInit][]) {
      const res = await a.request(path, init);
      expect(res.status, path).toBe(404);
      expect(ErrorSchema.safeParse(await res.json()).success, path).toBe(true);
    }
  });

  it('honours the query parameters', async () => {
    const a = app();
    const res = await a.request('/hamsters?rarity=common&page_size=2&page=1');
    const body = HamsterListSchema.parse(await res.json());
    expect(body.items).toHaveLength(2);
    expect(body.items.every((h) => h.rarity === 'common')).toBe(true);
    expect(body.page_size).toBe(2);

    const rejected = await a.request('/hamsters?page_size=1000');
    expect(rejected.status).toBe(422);
    expect(await rejected.json()).toMatchObject({ code: 'VALIDATION_ERROR' });
  });

  it('has a completion whose parts add up to the whole', () => {
    // The breakdown drifted from the total once already: `total: 280` sat next
    // to four rarity totals summing to 288. C builds the completion UI from
    // this, so the invariant is asserted rather than eyeballed.
    const tiers = Object.values(MOCK_COMPLETION.by_rarity);
    expect(tiers.reduce((n, t) => n + t.total, 0)).toBe(MOCK_TOTAL_CARDS);
    expect(tiers.reduce((n, t) => n + t.owned, 0)).toBe(MOCK_COMPLETION.owned);
    const percent = (MOCK_COMPLETION.owned / MOCK_COMPLETION.total) * 100;
    expect(MOCK_COMPLETION.percent).toBeCloseTo(percent, 1);
  });

  it('carries the awkward data that catches layout bugs early', () => {
    expect(MOCK_HAMSTERS.some((h) => h.likes === null)).toBe(true);
    expect(MOCK_HAMSTERS.some((h) => h.description.length > 200)).toBe(true);
    expect(MOCK_HAMSTERS.some((h) => /[éèêçàû’]/.test(h.name + h.description))).toBe(true);
    expect(MOCK_HAMSTERS.some((h) => h.tags.length === 0)).toBe(true);
    expect(new Set(MOCK_HAMSTERS.map((h) => h.rarity)).size).toBe(4);
  });
});
