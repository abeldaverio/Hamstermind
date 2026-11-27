import { z } from '@hono/zod-openapi';

export const PublicUserSchema = z
  .object({
    id: z.uuid(),
    pseudo: z.string(),
    email: z.email(),
  })
  .openapi('PublicUser');

export const RarityProgressSchema = z
  .object({
    owned: z.number().int(),
    total: z.number().int(),
  })
  .openapi('RarityProgress');

/**
 * All four rarities are always present, even at zero. A partial object breaks
 * the Kotlin deserialisation, which expects four non-optional fields.
 */
export const CompletionSchema = z
  .object({
    owned: z.number().int(),
    total: z.number().int(),
    percent: z.number().openapi({ description: 'Rounded to one decimal place.' }),
    by_rarity: z.object({
      common: RarityProgressSchema,
      rare: RarityProgressSchema,
      'ultra-rare': RarityProgressSchema,
      legendary: RarityProgressSchema,
    }),
  })
  .openapi('Completion');

export const AuthResponseSchema = z
  .object({
    token: z.string(),
    user: PublicUserSchema,
  })
  .openapi('AuthResponse');

export type Completion = z.infer<typeof CompletionSchema>;
