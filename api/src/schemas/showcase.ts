import { z } from '@hono/zod-openapi';
import { HamsterSchema } from './hamster.js';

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
  .openapi('Showcase');

export type Showcase = z.infer<typeof ShowcaseSchema>;
