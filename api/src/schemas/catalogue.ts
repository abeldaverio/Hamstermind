import { z } from '@hono/zod-openapi';
import { HAMSTER_EXAMPLE, HamsterSchema, RaritySchema } from './hamster.js';

/**
 * Bounded in the spec, not in the handler, so the limit is visible to the
 * client. Without a cap a client asks for all 280 cards joined
 * in, and gets a response of several hundred kilobytes.
 */
export const PAGE_SIZE_MAX = 100;

export const HamsterListQuerySchema = z.object({
  rarity: RaritySchema.optional(),
  tag: z.string().optional(),
  page: z.coerce.number().int().min(1).default(1),
  page_size: z.coerce.number().int().min(1).max(PAGE_SIZE_MAX).default(50),
});

export const HamsterListSchema = z
  .object({
    items: z.array(HamsterSchema),
    page: z.number().int(),
    page_size: z.number().int(),
    total: z.number().int(),
  })
  .openapi('HamsterList', {
    example: { items: [HAMSTER_EXAMPLE], page: 1, page_size: 50, total: 280 },
  });

export const CollectionQuerySchema = z.object({
  rarity: RaritySchema.optional(),
  tag: z.string().optional(),
  sort: z.enum(['name', 'rarity', 'obtained']).default('name'),
});

export const CollectionItemSchema = z
  .object({
    hamster: HamsterSchema,
    amount: z.number().int().min(1),
    first_obtained_at: z.iso.datetime().openapi({
      description: 'ISO 8601 UTC.',
      example: '2026-11-26T08:00:00Z',
    }),
  })
  .openapi('CollectionItem');

export const CollectionSchema = z
  .object({
    items: z.array(CollectionItemSchema),
    total_owned: z.number().int(),
    total_cards: z.number().int(),
  })
  .openapi('Collection', {
    example: {
      items: [{ hamster: HAMSTER_EXAMPLE, amount: 7, first_obtained_at: '2026-11-26T08:00:00Z' }],
      total_owned: 120,
      total_cards: 280,
    },
  });

export const PackCardSchema = z
  .object({
    hamster: HamsterSchema,
    was_new: z.boolean().openapi({
      description: 'Whether the player did not already own this card at draw time.',
    }),
  })
  .openapi('PackCard');

export const PackOpeningSchema = z
  .object({
    pack_opening_id: z.uuid(),
    opened_at: z.iso.datetime().openapi({ example: '2026-11-26T08:00:00Z' }),
    cards: z.array(PackCardSchema).length(5).openapi({
      description: 'Always exactly 5 cards. Duplicates are possible within one pack.',
    }),
    pack_credit_left: z.number().int(),
    next_pack_in_seconds: z.number().int(),
  })
  .openapi('PackOpening', {
    example: {
      pack_opening_id: 'b2c3d4e5-f6a7-4b89-9c0d-1e2f3a4b5c6d',
      opened_at: '2026-11-26T08:00:00Z',
      cards: [
        { hamster: HAMSTER_EXAMPLE, was_new: true },
        { hamster: HAMSTER_EXAMPLE, was_new: false },
        { hamster: HAMSTER_EXAMPLE, was_new: true },
        { hamster: HAMSTER_EXAMPLE, was_new: false },
        { hamster: HAMSTER_EXAMPLE, was_new: true },
      ],
      pack_credit_left: 2,
      next_pack_in_seconds: 412,
    },
  });

/** One line of the inventory: a card, how many copies, and since when. */
export type CollectionItem = z.infer<typeof CollectionItemSchema>;

/** The 200 body of `POST /me/packs/open`. */
export type PackOpening = z.infer<typeof PackOpeningSchema>;
