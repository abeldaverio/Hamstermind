import { z } from '@hono/zod-openapi';
import { HAMSTER_EXAMPLE, HamsterSchema } from './hamster.js';

/** What the client sends for one slot. */
export const ShowcaseSlotInputSchema = z
  .object({
    position: z.number().int().min(1).max(9),
    hamster_id: z.uuid(),
  })
  .openapi('ShowcaseSlotInput');

/** What the API returns for one slot: the position plus the whole card. */
export const ShowcaseSlotSchema = z
  .object({
    position: z.number().int().min(1).max(9),
    hamster: HamsterSchema,
  })
  .openapi('ShowcaseSlot');

/**
 * The showcase: 9 slots at most, chosen by the player among the cards they own.
 * Adding, removing, replacing and reordering all go through the atomic
 * replacement of PUT /me/showcase; DELETE /me/showcase/{position} empties one.
 *
 * A card cannot occupy two positions (constraint showcase_slot_unique_card).
 */
export const ShowcaseSchema = z
  .object({
    title: z.string().max(128).nullable(),
    slots: z.array(ShowcaseSlotSchema).max(9),
    score: z.number().int(),
  })
  .openapi('Showcase', {
    example: {
      title: 'My legendaries',
      slots: [{ position: 1, hamster: HAMSTER_EXAMPLE }],
      score: 143,
    },
  });

export type Showcase = z.infer<typeof ShowcaseSchema>;

export const SHOWCASE_EXAMPLE = {
  title: 'My legendaries',
  slots: [{ position: 1, hamster: HAMSTER_EXAMPLE }],
  score: 143,
};

/** What the client sends for one slot, as a type. */
export type ShowcaseSlotInput = z.infer<typeof ShowcaseSlotInputSchema>;

/**
 * The body of PUT /me/showcase: the whole showcase, replaced in one shot.
 *
 * `title` is nullable AND optional, and both mean the same thing here — clear
 * it. This is a replacement, so an absent title describes a showcase without
 * one; `PATCH /me` is the endpoint where absent means "leave it alone". Making
 * it required would answer 422 to `{"slots":[]}`, which is exactly what the
 * editor's "clear everything" button sends.
 */
export const ShowcasePutBodySchema = z
  .object({
    title: z.string().max(128).nullable().optional(),
    slots: z.array(ShowcaseSlotInputSchema).max(9),
  })
  .openapi('ShowcasePutBody', {
    example: {
      title: 'My legendaries',
      slots: [{ position: 1, hamster_id: '0f1d2c3b-4a59-4687-9c2d-1e0f8a7b6c5d' }],
    },
  });

/** A position in the path of DELETE /me/showcase/{position}. */
export const ShowcasePositionParamSchema = z.object({
  position: z.coerce.number().int().min(1).max(9),
});

/** The 200 body of `GET /users/{pseudo}`: an allow-list, never a stripped row. */
export const PublicProfileSchema = z
  .object({
    pseudo: z.string(),
    created_at: z.iso.datetime().openapi({ example: '2026-11-01T12:00:00Z' }),
    completion_percent: z.number(),
    showcase: ShowcaseSchema,
  })
  .openapi('PublicProfile', {
    example: {
      pseudo: 'gauthier',
      created_at: '2026-11-01T12:00:00Z',
      completion_percent: 41.7,
      showcase: SHOWCASE_EXAMPLE,
    },
  });

export type PublicProfile = z.infer<typeof PublicProfileSchema>;
