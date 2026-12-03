import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { db } from '../src/db.js';
import type { Rarity } from '../src/db-types.js';
import { ShowcaseSchema } from '../src/schemas/showcase.js';
import { loadShowcase } from '../src/showcase/replace.js';
import { computeShowcaseScore } from '../src/showcase/score.js';

/**
 * `PUT /me/showcase` (7.1) and `DELETE /me/showcase/{position}` (7.8) against
 * the real database.
 *
 * Every test starts from an account that owns twelve known cards, so the
 * ownership check and the score are asserted against chosen rarities rather
 * than whatever a booster happened to draw.
 */
const EMAIL_PREFIX = 'show-test-';
const PSEUDO_PREFIX = 'showtest';

const app = createApp({ mock: false });

type Account = { id: string; token: string };
let me: Account;
let other: Account;

/** Twelve owned cards: three of each rarity. */
let owned: Record<Rarity, string[]>;
/** A card that exists in the catalogue and that nobody owns. */
let unowned = '';

const put = (token: string, body: unknown) =>
  app.request('/me/showcase', {
    method: 'PUT',
    headers: { authorization: `Bearer ${token}`, 'content-type': 'application/json' },
    body: JSON.stringify(body),
  });

const del = (token: string, position: string | number) =>
  app.request(`/me/showcase/${position}`, {
    method: 'DELETE',
    headers: { authorization: `Bearer ${token}` },
  });

const slotRows = (userId: string) =>
  db
    .selectFrom('showcase_slot')
    .select(['position', 'hamster_id'])
    .where('user_id', '=', userId)
    .orderBy('position')
    .execute();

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

async function register(name: string): Promise<Account> {
  const res = await app.request('/auth/register', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({
      email: `${EMAIL_PREFIX}${name}@example.test`,
      pseudo: `${PSEUDO_PREFIX}-${name}`,
      password: 'password1',
    }),
  });
  expect(res.status).toBe(201);
  const body = (await res.json()) as { token: string; user: { id: string } };
  return { id: body.user.id, token: body.token };
}

beforeAll(async () => {
  const rarities: Rarity[] = ['common', 'rare', 'ultra-rare', 'legendary'];
  const picked = await Promise.all(
    rarities.map(async (rarity) => {
      const rows = await db
        .selectFrom('hamsters')
        .select('id')
        .where('rarity', '=', rarity)
        .orderBy('id')
        .limit(3)
        .execute();
      return [rarity, rows.map((r) => r.id)] as const;
    }),
  );
  owned = Object.fromEntries(picked) as Record<Rarity, string[]>;

  const free = await db
    .selectFrom('hamsters')
    .select('id')
    .where('id', 'not in', Object.values(owned).flat())
    .orderBy('id')
    .limit(1)
    .executeTakeFirstOrThrow();
  unowned = free.id;
});

beforeEach(async () => {
  await wipe();
  [me, other] = await Promise.all([register('me'), register('other')]);
  await db
    .insertInto('collection')
    .values(
      Object.values(owned)
        .flat()
        .map((hamster_id) => ({ user_id: me.id, hamster_id, amount: 1 })),
    )
    .execute();
});

afterAll(async () => {
  await wipe();
  await db.destroy();
});

describe('PUT /me/showcase', () => {
  it('replaces an empty showcase with one card', async () => {
    const res = await put(me.token, {
      title: 'My legendaries',
      slots: [{ position: 1, hamster_id: owned.legendary[0]! }],
    });
    expect(res.status).toBe(200);

    const body = ShowcaseSchema.parse(await res.json());
    expect(body.title).toBe('My legendaries');
    expect(body.slots).toHaveLength(1);
    expect(body.slots[0]!.position).toBe(1);
    expect(body.slots[0]!.hamster.id).toBe(owned.legendary[0]);
    expect(body.score).toBe(30);

    expect(await slotRows(me.id)).toHaveLength(1);
  });

  it('is a replacement: nine slots down to three leaves three rows', async () => {
    const nine = Object.values(owned)
      .flat()
      .slice(0, 9)
      .map((hamster_id, i) => ({ position: i + 1, hamster_id }));
    expect((await put(me.token, { title: null, slots: nine })).status).toBe(200);
    expect(await slotRows(me.id)).toHaveLength(9);

    const three = nine.slice(0, 3);
    const body = ShowcaseSchema.parse(await (await put(me.token, { title: null, slots: three })).json());
    expect(body.slots).toHaveLength(3);

    // The other six are GONE, not left behind at their old positions.
    const rows = await slotRows(me.id);
    expect(rows.map((r) => r.position)).toEqual([1, 2, 3]);
  });

  it('empties the showcase on an empty array, with no title key at all', async () => {
    await put(me.token, {
      title: 'something',
      slots: [{ position: 4, hamster_id: owned.rare[0]! }],
    });

    // `{"slots":[]}` is what the editor's "clear everything" button sends, and
    // a required `title` would answer 422 to it. Absent and null both clear.
    const res = await put(me.token, { slots: [] });
    expect(res.status).toBe(200);

    const body = ShowcaseSchema.parse(await res.json());
    expect(body.slots).toEqual([]);
    expect(body.score).toBe(0);
    expect(body.title).toBeNull();
    expect(await slotRows(me.id)).toHaveLength(0);
  });

  it('is idempotent: the same body twice gives the same showcase', async () => {
    const payload = {
      title: 'Twice',
      slots: [
        { position: 2, hamster_id: owned.rare[0]! },
        { position: 5, hamster_id: owned.legendary[1]! },
      ],
    };
    const first = ShowcaseSchema.parse(await (await put(me.token, payload)).json());
    const second = ShowcaseSchema.parse(await (await put(me.token, payload)).json());
    expect(second).toEqual(first);
    expect(await slotRows(me.id)).toHaveLength(2);
  });

  it('sorts the slots by ascending position, whatever order they arrive in', async () => {
    const body = ShowcaseSchema.parse(
      await (
        await put(me.token, {
          title: null,
          slots: [
            { position: 9, hamster_id: owned.common[0]! },
            { position: 1, hamster_id: owned.legendary[0]! },
            { position: 5, hamster_id: owned.rare[0]! },
          ],
        })
      ).json(),
    );
    expect(body.slots.map((s) => s.position)).toEqual([1, 5, 9]);
    // Each slot carries the whole card, not just an id.
    for (const slot of body.slots) {
      expect(Object.keys(slot.hamster).sort()).toEqual(
        ['artist', 'description', 'id', 'image_url', 'likes', 'name', 'rarity', 'source_url', 'tags'].sort(),
      );
    }
  });

  it('scores with the weights of 7.2', async () => {
    const body = ShowcaseSchema.parse(
      await (
        await put(me.token, {
          title: null,
          slots: [
            { position: 1, hamster_id: owned.legendary[0]! },
            { position: 2, hamster_id: owned['ultra-rare'][0]! },
            { position: 3, hamster_id: owned.rare[0]! },
            { position: 4, hamster_id: owned.common[0]! },
          ],
        })
      ).json(),
    );
    // 30 + 10 + 3 + 1
    expect(body.score).toBe(44);
    expect(body.score).toBe(
      computeShowcaseScore(body.slots.map((s) => s.hamster.rarity)),
    );
  });

  it('refuses a card the player does not own, and writes nothing', async () => {
    const before = ShowcaseSchema.parse(
      await (
        await put(me.token, {
          title: 'kept',
          slots: [{ position: 1, hamster_id: owned.rare[0]! }],
        })
      ).json(),
    );

    const res = await put(me.token, {
      title: 'overwritten?',
      slots: [
        { position: 1, hamster_id: owned.rare[0]! },
        { position: 2, hamster_id: unowned },
      ],
    });
    expect(res.status).toBe(422);
    const error = (await res.json()) as { code: string; message: string };
    expect(error.code).toBe('CARD_NOT_OWNED');
    // C needs to know WHICH card to drop from the editor.
    expect(error.message).toContain(unowned);

    /**
     * Read back from the database, NOT by sending the original body again —
     * that would overwrite whatever damage had been done and pass either way.
     *
     * The check runs before the transaction, so the old slot AND the old title
     * are untouched. Detecting this mid-insert would have deleted them.
     */
    expect(await slotRows(me.id)).toEqual([{ position: 1, hamster_id: owned.rare[0]! }]);
    const stillTitled = await db
      .selectFrom('user')
      .select('showcase_title')
      .where('id', '=', me.id)
      .executeTakeFirstOrThrow();
    expect(stillTitled.showcase_title).toBe('kept');
    expect(before.slots).toHaveLength(1);
  });

  it('refuses two slots at the same position, before writing', async () => {
    const res = await put(me.token, {
      title: null,
      slots: [
        { position: 3, hamster_id: owned.rare[0]! },
        { position: 3, hamster_id: owned.common[0]! },
      ],
    });
    expect(res.status).toBe(422);
    expect(await res.json()).toMatchObject({ code: 'DUPLICATE_POSITION' });
    expect(await slotRows(me.id)).toHaveLength(0);
  });

  it('refuses the same card in two positions, with a 422 and not a 500', async () => {
    // The database would raise `showcase_slot_unique_card` and that would come
    // out as an INTERNAL_ERROR. The rule exists because the best showcase under
    // the score would otherwise be nine copies of one legendary.
    const res = await put(me.token, {
      title: null,
      slots: [
        { position: 1, hamster_id: owned.legendary[0]! },
        { position: 2, hamster_id: owned.legendary[0]! },
      ],
    });
    expect(res.status).toBe(422);
    expect(await res.json()).toMatchObject({ code: 'DUPLICATE_CARD' });
    expect(await slotRows(me.id)).toHaveLength(0);
  });

  it('rejects out-of-range positions, a tenth slot and a long title', async () => {
    const card = owned.common[0]!;
    const bodies: [string, unknown][] = [
      ['position 0', { title: null, slots: [{ position: 0, hamster_id: card }] }],
      ['position 10', { title: null, slots: [{ position: 10, hamster_id: card }] }],
      [
        'ten slots',
        {
          title: null,
          slots: Array.from({ length: 10 }, (_, i) => ({ position: i + 1, hamster_id: card })),
        },
      ],
      ['129-char title', { title: 'x'.repeat(129), slots: [] }],
      ['hamster_id not a uuid', { title: null, slots: [{ position: 1, hamster_id: 'nope' }] }],
    ];

    for (const [label, body] of bodies) {
      const res = await put(me.token, body);
      expect(res.status, label).toBe(422);
      expect(await res.json(), label).toMatchObject({ code: 'VALIDATION_ERROR' });
      // The CHECK in the database is a safety net; zod answers first, so none
      // of these ever reaches Postgres.
      expect(await slotRows(me.id), label).toHaveLength(0);
    }
  });

  it('needs a token', async () => {
    const res = await app.request('/me/showcase', {
      method: 'PUT',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ title: null, slots: [] }),
    });
    expect(res.status).toBe(401);
  });

  it('documents both business error codes on the route', async () => {
    const spec = (await (await app.request('/openapi.json')).json()) as {
      paths: Record<string, Record<string, { responses: Record<string, { description: string }> }>>;
    };
    const op = spec.paths['/me/showcase']!.put!;
    expect(Object.keys(op.responses).sort()).toEqual(['200', '401', '422']);
    expect(op.responses['422']!.description).toContain('CARD_NOT_OWNED');
    expect(op.responses['422']!.description).toContain('DUPLICATE_POSITION');
  });
});

describe('DELETE /me/showcase/{position}', () => {
  const fill = () =>
    put(me.token, {
      title: 'Mine',
      slots: [
        { position: 1, hamster_id: owned.legendary[0]! },
        { position: 2, hamster_id: owned.rare[0]! },
        { position: 3, hamster_id: owned.common[0]! },
      ],
    });

  it('empties one slot with 204 and no body', async () => {
    await fill();

    const res = await del(me.token, 2);
    expect(res.status).toBe(204);
    expect(await res.text()).toBe('');

    const rows = await slotRows(me.id);
    expect(rows.map((r) => r.position)).toEqual([1, 3]);
  });

  it('leaves the score consistent with 7.2 over the remaining slots', async () => {
    await fill();
    // 30 + 3 + 1 before, 3 + 1 after: the legendary leaves the display, not the
    // collection.
    expect((await loadShowcase(db, me.id)).score).toBe(34);

    await del(me.token, 1);

    // Read the showcase as 7.3 will read it, rather than rebuilding it with
    // another PUT, which would prove nothing about what DELETE left behind.
    const after = await loadShowcase(db, me.id);
    expect(after.slots.map((slot) => slot.position)).toEqual([2, 3]);
    expect(after.score).toBe(4);
    expect(after.score).toBe(computeShowcaseScore(after.slots.map((s) => s.hamster.rarity)));
    // The title is not touched by a slot deletion.
    expect(after.title).toBe('Mine');
  });

  it('404s a position that is already empty', async () => {
    await fill();
    expect((await del(me.token, 7)).status).toBe(404);

    // And twice on the same position: the second one has nothing left to empty.
    expect((await del(me.token, 1)).status).toBe(204);
    const res = await del(me.token, 1);
    expect(res.status).toBe(404);
    expect(await res.json()).toMatchObject({ code: 'NOT_FOUND' });
  });

  it('422s a position outside 1..9 or not a number', async () => {
    for (const position of [0, 10, 99, 'abc', '1.5']) {
      const res = await del(me.token, position);
      expect(res.status, String(position)).toBe(422);
      expect(await res.json(), String(position)).toMatchObject({ code: 'VALIDATION_ERROR' });
    }
  });

  it('keeps the card in the collection: a slot is not a card', async () => {
    await fill();
    await del(me.token, 1);

    const row = await db
      .selectFrom('collection')
      .select('amount')
      .where('user_id', '=', me.id)
      .where('hamster_id', '=', owned.legendary[0]!)
      .executeTakeFirst();
    expect(row?.amount).toBe(1);
  });

  it('cannot touch another player slot', async () => {
    await fill();

    // `other` owns nothing and has an empty showcase: position 1 is empty FOR
    // THEM, so it is a 404 — and `me`'s slot 1 must survive.
    const res = await del(other.token, 1);
    expect(res.status).toBe(404);
    expect((await slotRows(me.id)).map((r) => r.position)).toEqual([1, 2, 3]);
  });

  it('needs a token', async () => {
    expect((await app.request('/me/showcase/1', { method: 'DELETE' })).status).toBe(401);
  });
});
