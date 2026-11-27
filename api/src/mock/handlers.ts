import { SignJWT } from 'jose';
import { apiError } from '../errors.js';
import { env } from '../env.js';
import type { App } from '../app.js';
import {
  CollectionSchema,
  HamsterListSchema,
  PackOpeningSchema,
} from '../schemas/catalogue.js';
import { HamsterSchema } from '../schemas/hamster.js';
import { MeSchema } from '../schemas/me.js';
import { PublicProfileSchema, ShowcaseSchema } from '../schemas/showcase.js';
import { AuthResponseSchema } from '../schemas/user.js';
import {
  MOCK_COLLECTION_ITEMS,
  MOCK_COMPLETION,
  MOCK_HAMSTERS,
  MOCK_SHOWCASE,
  MOCK_TOTAL_CARDS,
  MOCK_USER,
} from './fixtures.js';
import {
  clearShowcaseSlotRoute,
  deleteMeRoute,
  getCollectionRoute,
  getHamsterRoute,
  getMeRoute,
  getPublicProfileRoute,
  listHamstersRoute,
  loginRoute,
  openPackRoute,
  registerRoute,
  replaceShowcaseRoute,
  updateMeRoute,
} from '../routes/index.js';
import type { z } from '@hono/zod-openapi';

/**
 * Every mock response is validated against the route's own schema before it
 * goes out. A mock that has drifted from the spec is worse than no mock: B and
 * C would code against a shape that the real API never returns.
 */
function checked<T extends z.ZodType>(schema: T, payload: unknown): z.infer<T> {
  const result = schema.safeParse(payload);
  if (!result.success) {
    console.error('MOCK FIXTURE DOES NOT MATCH THE SPEC:', result.error.issues);
    throw new Error('mock fixture does not match its schema');
  }
  return result.data as z.infer<T>;
}

const secret = new TextEncoder().encode(env.JWT_SECRET);

/**
 * A really signed token, not a dummy string: B has to be able to exercise his
 * interceptor and his token storage with no special case, and this token also
 * has to pass the real middleware of issue 3.6.
 */
async function mockToken(): Promise<string> {
  return new SignJWT({ sub: MOCK_USER.id })
    .setProtectedHeader({ alg: 'HS256' })
    .setIssuedAt()
    .setExpirationTime('7d')
    .sign(secret);
}

/**
 * Pack counter, in memory. Four openings succeed, the fifth answers
 * NO_PACK_AVAILABLE, so B can build the "no packs left" screen without waiting
 * for the real accrual. Restarting the server resets it.
 */
const PACKS_ALLOWED = 4;
let packsOpened = 0;

export function resetMockState(): void {
  packsOpened = 0;
}

const me = () => ({
  ...MOCK_USER,
  pack_credit: Math.max(0, PACKS_ALLOWED - packsOpened),
  next_pack_in_seconds: 412,
  showcase_title: MOCK_SHOWCASE.title,
  completion: MOCK_COMPLETION,
});

export function mountMock(app: App): void {
  app.openapi(registerRoute, async (c) => {
    const body = c.req.valid('json');
    // Triggerable error cases, documented in api/README.md.
    if (body.email === 'taken@example.com') throw apiError('EMAIL_TAKEN');
    if (body.pseudo === 'taken') throw apiError('PSEUDO_TAKEN');
    return c.json(
      checked(AuthResponseSchema, {
        token: await mockToken(),
        user: { ...MOCK_USER, email: body.email, pseudo: body.pseudo },
      }),
      201,
    );
  });

  app.openapi(loginRoute, async (c) => {
    const body = c.req.valid('json');
    if (body.password !== 'password') throw apiError('INVALID_CREDENTIALS');
    return c.json(
      checked(AuthResponseSchema, {
        token: await mockToken(),
        user: { ...MOCK_USER, email: body.email },
      }),
      200,
    );
  });

  app.openapi(getMeRoute, (c) => c.json(checked(MeSchema, me()), 200));

  app.openapi(updateMeRoute, (c) => {
    const body = c.req.valid('json');
    if (body.email === 'taken@example.com') throw apiError('EMAIL_TAKEN');
    if (body.pseudo === 'taken') throw apiError('PSEUDO_TAKEN');
    if (body.current_password && body.current_password !== 'password') {
      throw apiError('INVALID_CREDENTIALS');
    }
    return c.json(
      checked(MeSchema, {
        ...me(),
        ...(body.pseudo ? { pseudo: body.pseudo } : {}),
        ...(body.email ? { email: body.email } : {}),
        ...(body.showcase_title !== undefined ? { showcase_title: body.showcase_title } : {}),
      }),
      200,
    );
  });

  app.openapi(deleteMeRoute, (c) => {
    if (c.req.valid('json').password !== 'password') throw apiError('INVALID_CREDENTIALS');
    return c.body(null, 204);
  });

  app.openapi(listHamstersRoute, (c) => {
    const { rarity, tag, page, page_size } = c.req.valid('query');
    let items = MOCK_HAMSTERS;
    if (rarity) items = items.filter((h) => h.rarity === rarity);
    if (tag) items = items.filter((h) => h.tags.includes(tag));
    const start = (page - 1) * page_size;
    return c.json(
      checked(HamsterListSchema, {
        items: items.slice(start, start + page_size),
        page,
        page_size,
        total: items.length,
      }),
      200,
    );
  });

  app.openapi(getHamsterRoute, (c) => {
    const hamster = MOCK_HAMSTERS.find((h) => h.id === c.req.valid('param').id);
    if (!hamster) throw apiError('NOT_FOUND');
    return c.json(checked(HamsterSchema, hamster), 200);
  });

  app.openapi(getCollectionRoute, (c) => {
    const { rarity, tag, sort } = c.req.valid('query');
    let items = MOCK_COLLECTION_ITEMS;
    if (rarity) items = items.filter((i) => i.hamster.rarity === rarity);
    if (tag) items = items.filter((i) => i.hamster.tags.includes(tag));
    const sorted = [...items].sort((a, b) => {
      if (sort === 'obtained') return a.first_obtained_at.localeCompare(b.first_obtained_at);
      if (sort === 'rarity') return a.hamster.rarity.localeCompare(b.hamster.rarity);
      return a.hamster.name.localeCompare(b.hamster.name);
    });
    return c.json(
      checked(CollectionSchema, {
        items: sorted,
        total_owned: MOCK_COMPLETION.owned,
        total_cards: MOCK_TOTAL_CARDS,
      }),
      200,
    );
  });

  app.openapi(openPackRoute, (c) => {
    if (packsOpened >= PACKS_ALLOWED) throw apiError('NO_PACK_AVAILABLE');
    packsOpened += 1;
    // Exactly 5 cards, and never all new: the duplicate case has to be visible
    // in the reveal animation from the first run.
    const picks = [0, 3, 5, 7, 5].map((i) => MOCK_HAMSTERS[i]!);
    return c.json(
      checked(PackOpeningSchema, {
        pack_opening_id: `b2c3d4e5-f6a7-4b89-9c0d-1e2f3a4b5c6${packsOpened}`,
        opened_at: new Date().toISOString().replace(/\.\d{3}Z$/, 'Z'),
        cards: picks.map((hamster, i) => ({ hamster, was_new: i !== 4 && i !== 2 })),
        pack_credit_left: PACKS_ALLOWED - packsOpened,
        next_pack_in_seconds: 412,
      }),
      200,
    );
  });

  app.openapi(replaceShowcaseRoute, (c) => {
    const body = c.req.valid('json');
    const positions = body.slots.map((s) => s.position);
    if (new Set(positions).size !== positions.length) throw apiError('DUPLICATE_POSITION');
    const ids = body.slots.map((s) => s.hamster_id);
    if (new Set(ids).size !== ids.length) throw apiError('DUPLICATE_CARD');
    const owned = new Set(MOCK_COLLECTION_ITEMS.map((i) => i.hamster.id));
    if (ids.some((id) => !owned.has(id))) throw apiError('CARD_NOT_OWNED');

    const slots = body.slots
      .map((s) => ({
        position: s.position,
        hamster: MOCK_COLLECTION_ITEMS.find((i) => i.hamster.id === s.hamster_id)!.hamster,
      }))
      .sort((a, b) => a.position - b.position);
    return c.json(
      checked(ShowcaseSchema, { title: body.title, slots, score: slots.length * 35 }),
      200,
    );
  });

  app.openapi(clearShowcaseSlotRoute, (c) => {
    const { position } = c.req.valid('param');
    const filled = MOCK_SHOWCASE.slots.some((s) => s.position === position);
    if (!filled) throw apiError('NOT_FOUND');
    return c.body(null, 204);
  });

  app.openapi(getPublicProfileRoute, (c) => {
    const { pseudo } = c.req.valid('param');
    if (pseudo !== MOCK_USER.pseudo) throw apiError('NOT_FOUND');
    return c.json(
      checked(PublicProfileSchema, {
        pseudo,
        created_at: '2026-11-01T12:00:00Z',
        completion_percent: MOCK_COMPLETION.percent,
        showcase: MOCK_SHOWCASE,
      }),
      200,
    );
  });
}
