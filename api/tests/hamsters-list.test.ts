import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { listHamsters } from '../src/catalogue/hamsters.js';
import { db } from '../src/db.js';
import { HamsterListSchema, PAGE_SIZE_MAX } from '../src/schemas/catalogue.js';
import { HamsterSchema } from '../src/schemas/hamster.js';

/**
 * `GET /hamsters` against the real seeded catalogue (6.1).
 *
 * Read-only on `hamsters`, so there is nothing to clean up there. The tag
 * filter is the exception: tags are out of scope and both tables are empty, so
 * the only way to test the filter at all is to insert a label and two links,
 * then delete them — which is also the only way to prove the EXISTS does not
 * duplicate a card carrying two matching tags.
 */
const TAG_PREFIX = 'tagtest-';

const app = createApp({ mock: false });

/** One real account, for the bearer token the route requires. */
const EMAIL = 'cat-test-ok@example.test';
const PSEUDO = 'cattest-ok';
let token = '';

/** The real catalogue's shape, read once instead of hardcoded. */
let totalCards = 0;
let legendaryCount = 0;

const list = (query = '') =>
  app.request(`/hamsters${query}`, { headers: { authorization: `Bearer ${token}` } });

const page = async (query = '') => HamsterListSchema.parse(await (await list(query)).json());

async function wipe() {
  await db.deleteFrom('user').where('email', '=', EMAIL).execute();
  await db.deleteFrom('tag').where('label', 'like', `${TAG_PREFIX}%`).execute();
}

beforeAll(async () => {
  await wipe();
  const res = await app.request('/auth/register', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ email: EMAIL, pseudo: PSEUDO, password: 'password1' }),
  });
  expect(res.status).toBe(201);
  token = ((await res.json()) as { token: string }).token;

  const counts = await db
    .selectFrom('hamsters')
    .select((eb) => [
      eb.fn.countAll<string>().as('total'),
      eb.fn
        .count<string>('id')
        .filterWhere('rarity', '=', 'legendary')
        .as('legendary'),
    ])
    .executeTakeFirstOrThrow();
  totalCards = Number(counts.total);
  legendaryCount = Number(counts.legendary);
});

afterAll(async () => {
  await wipe();
  await db.destroy();
});

describe('GET /hamsters', () => {
  it('defaults to the first 50 cards and reports the real total', async () => {
    const body = await page();
    expect(body.page).toBe(1);
    expect(body.page_size).toBe(50);
    expect(body.items).toHaveLength(50);
    // 280, not the 288 of the ticket text: 288 is the number of Instagram
    // posts, 8 of which were rejected by hand. Read from the table, never
    // hardcoded — the next assertion is what makes that claim true.
    expect(body.total).toBe(totalCards);
    expect(totalCards).toBe(280);
  });

  it('returns the last short page, then an empty one — never an error', async () => {
    const last = Math.ceil(totalCards / 50);
    const lastPage = await page(`?page=${last}&page_size=50`);
    expect(lastPage.items).toHaveLength(totalCards - (last - 1) * 50);
    expect(lastPage.total).toBe(totalCards);

    // A page past the end is an empty list: the Android infinite scroll stops
    // on an empty page and would treat a 404 as a network failure.
    const past = await page(`?page=${last + 1}&page_size=50`);
    expect(past.items).toEqual([]);
    expect(past.total).toBe(totalCards);
    expect(past.page).toBe(last + 1);
  });

  it('paginates without repeating or losing a card, over the whole catalogue', async () => {
    // The ordering pitfall: with no explicit ORDER BY, PostgreSQL promises
    // nothing between two queries and cards appear twice or vanish. Walking
    // every page and counting distinct ids is the only assertion that catches it.
    const seen: string[] = [];
    for (let p = 1; p <= Math.ceil(totalCards / 100); p++) {
      const body = await page(`?page=${p}&page_size=100`);
      seen.push(...body.items.map((item) => item.id));
    }
    expect(seen).toHaveLength(totalCards);
    expect(new Set(seen).size).toBe(totalCards);
  });

  it('orders by name with id as the tie-breaker, stably', async () => {
    const body = await page('?page_size=100');
    const names = body.items.map((item) => item.name);
    expect([...names].sort((a, b) => (a < b ? -1 : a > b ? 1 : 0))).toEqual(names);

    // Same request twice, same order: an unstable sort would reshuffle
    // namesakes, and the generated card names are NOT unique.
    expect((await page('?page_size=100')).items.map((i) => i.id)).toEqual(
      body.items.map((i) => i.id),
    );
  });

  it('filters by rarity and counts only what it filtered', async () => {
    const body = await page('?rarity=legendary');
    expect(body.total).toBe(legendaryCount);
    expect(body.items).toHaveLength(legendaryCount);
    expect(body.items.every((item) => item.rarity === 'legendary')).toBe(true);
    // The whole point of a filtered count: returning 280 here makes the
    // Android scroll keep asking for pages that do not exist.
    expect(body.total).toBeLessThan(totalCards);
  });

  it('rejects an unknown rarity and an oversized page', async () => {
    for (const query of ['?rarity=zzz', `?page_size=${PAGE_SIZE_MAX + 400}`, '?page=0']) {
      const res = await list(query);
      expect(res.status, query).toBe(422);
      expect(await res.json(), query).toMatchObject({ code: 'VALIDATION_ERROR' });
    }
  });

  it('maps the renamed columns on every item', async () => {
    const body = await page('?page_size=100');
    for (const item of body.items) {
      // image_url <- hamsters.url, source_url <- hamsters.source. Getting this
      // mapping wrong in one endpoint only is the bug this asserts away.
      expect(item.image_url, item.id).toMatch(/^https:\/\/www\.instagram\.com\/p\/[\w-]+\/media/);
      expect(item.source_url, item.id).toMatch(/^https:\/\/www\.instagram\.com\/p\//);
      expect(item.artist.length).toBeGreaterThan(0);
    }
  });

  it('accepts likes being null on the whole catalogue', async () => {
    // NULL on all 280 rows until EPIC-1 runs with an Instagram login (#4).
    // A non-nullable declaration would 500 the endpoint on the starting data.
    const body = await page('?page_size=100');
    expect(body.items.every((item) => item.likes === null)).toBe(true);
  });

  it('serialises tags as an empty array, never null or absent', async () => {
    const body = await page('?page_size=100');
    expect(body.items.every((item) => Array.isArray(item.tags) && item.tags.length === 0)).toBe(
      true,
    );
  });

  it('needs a token', async () => {
    expect((await app.request('/hamsters')).status).toBe(401);
  });
});

describe('the tag filter, which matches nothing today', () => {
  it('filters on a label and counts a card once even with two matching tags', async () => {
    const [first, second] = await db
      .selectFrom('hamsters')
      .select('id')
      .orderBy('id')
      .limit(2)
      .execute();

    const label = `${TAG_PREFIX}chaos`;
    const other = `${TAG_PREFIX}chaos2`;
    const tags = await db
      .insertInto('tag')
      .values([{ label }, { label: other }])
      .returning(['id', 'label'])
      .execute();
    const byLabel = new Map(tags.map((t) => [t.label, t.id]));

    // The first card carries BOTH tags: a join would return it twice and
    // `total` would say 2 where it must say 1.
    await db
      .insertInto('hamster_tag')
      .values([
        { hamster_id: first!.id, tag_id: byLabel.get(label)! },
        { hamster_id: first!.id, tag_id: byLabel.get(other)! },
        { hamster_id: second!.id, tag_id: byLabel.get(label)! },
      ])
      .execute();

    const body = await page(`?tag=${encodeURIComponent(label)}`);
    expect(body.total).toBe(2);
    expect(body.items).toHaveLength(2);
    expect(new Set(body.items.map((i) => i.id)).size).toBe(2);

    // And the aggregation is real, not a hardcoded `[]`: the card with two
    // tags lists both, sorted.
    const withTwo = body.items.find((i) => i.id === first!.id);
    expect(withTwo?.tags).toEqual([label, other].sort());

    // Deleting the labels cascades the links, leaving the catalogue as it was.
    await db.deleteFrom('tag').where('label', 'like', `${TAG_PREFIX}%`).execute();
    expect((await page(`?tag=${encodeURIComponent(label)}`)).total).toBe(0);
  });

  it('returns an empty page for any tag, the tables being empty', async () => {
    const body = await page('?tag=chaos');
    expect(body.items).toEqual([]);
    expect(body.total).toBe(0);
  });
});

describe('listHamsters, directly', () => {
  it('applies the same filters to the page and to the count', async () => {
    // The two must never diverge: one function builds both WHERE clauses.
    const { items, total } = await listHamsters(db, { rarity: 'ultra-rare' }, 1, 5);
    expect(items).toHaveLength(5);
    expect(items.every((i) => i.rarity === 'ultra-rare')).toBe(true);

    const counted = await db
      .selectFrom('hamsters')
      .select((eb) => eb.fn.countAll<string>().as('n'))
      .where('rarity', '=', 'ultra-rare')
      .executeTakeFirstOrThrow();
    expect(total).toBe(Number(counted.n));
  });
});

describe('GET /hamsters/{id}', () => {
  const one = (id: string) =>
    app.request(`/hamsters/${id}`, { headers: { authorization: `Bearer ${token}` } });

  it('returns the very same object as the list does', async () => {
    // The pitfall this closes: `image_url` built differently in the two
    // endpoints means the detail page shows a different image from the grid,
    // and nobody notices until the defence. Strict JSON equality, not a
    // field-by-field spot check.
    const fromList = (await page('?page_size=3')).items[1]!;

    const res = await one(fromList.id);
    expect(res.status).toBe(200);
    const detail = HamsterSchema.parse(await res.json());
    expect(detail).toEqual(fromList);
  });

  it('404s a valid uuid that is not in the catalogue', async () => {
    const res = await one('00000000-0000-4000-8000-000000000000');
    expect(res.status).toBe(404);
    expect(await res.json()).toMatchObject({ code: 'NOT_FOUND' });
  });

  it('422s a malformed id instead of 500ing on the cast', async () => {
    // Without the uuid check in the schema, Postgres rejects the comparison
    // and the player gets an INTERNAL_ERROR for a typo.
    for (const bad of ['not-a-uuid', '42', 'null']) {
      const res = await one(bad);
      expect(res.status, bad).toBe(422);
      expect(await res.json(), bad).toMatchObject({ code: 'VALIDATION_ERROR' });
    }
  });

  it('serialises tags as [] and keeps likes nullable', async () => {
    const id = (await page('?page_size=1')).items[0]!.id;
    const detail = HamsterSchema.parse(await (await one(id)).json());
    expect(detail.tags).toEqual([]);
    expect(detail.likes).toBeNull();
  });

  it('needs a token', async () => {
    const id = (await page('?page_size=1')).items[0]!.id;
    expect((await app.request(`/hamsters/${id}`)).status).toBe(401);
  });

  it('documents both the 200 and the 404', async () => {
    const spec = (await (await app.request('/openapi.json')).json()) as {
      paths: Record<string, Record<string, { responses: Record<string, unknown> }>>;
    };
    const op = spec.paths['/hamsters/{id}']!.get!;
    expect(Object.keys(op.responses).sort()).toEqual(['200', '401', '404', '422']);
  });
});
