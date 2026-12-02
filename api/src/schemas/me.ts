import { z } from '@hono/zod-openapi';
import { EmailSchema, PseudoSchema } from './identity.js';
import { CompletionSchema } from './user.js';

export const MeSchema = z
  .object({
    id: z.uuid(),
    pseudo: z.string(),
    email: z.email(),
    pack_credit: z.number().int(),
    next_pack_in_seconds: z.number().int().openapi({
      description: 'Seconds until the next credit. 0 when the 10-credit cap is reached.',
    }),
    showcase_title: z.string().max(128).nullable(),
    completion: CompletionSchema,
  })
  .openapi('Me');

/**
 * Only these five fields are writable. `pack_credit` and `last_accrual_at` must
 * never be reachable from a request body: a blind spread of the payload lets a
 * player grant themselves boosters. zod strips unknown keys by default, which
 * is the first line of that defence.
 */
export const PatchMeBodySchema = z
  .object({
    // Same rules as registration: a pseudo that cannot be reached through
    // GET /users/{pseudo} must not be creatable by renaming either.
    pseudo: PseudoSchema.optional(),
    email: EmailSchema.optional(),
    showcase_title: z.string().max(128).nullable().optional(),
    current_password: z.string().min(1).optional(),
    new_password: z.string().min(8).max(200).optional(),
  })
  .refine((body) => Object.keys(body).length > 0, {
    message: 'at least one field must be provided',
  })
  .refine((body) => !body.new_password || !!body.current_password, {
    message: 'new_password requires current_password',
  })
  .openapi('PatchMeBody', {
    example: { pseudo: 'gauthier2', showcase_title: 'My legendaries' },
  });

export const DeleteMeBodySchema = z
  .object({ password: z.string().min(1) })
  .openapi('DeleteMeBody', { example: { password: 'correct horse battery' } });

/** What GET /me and PATCH /me both return. */
export type Me = z.infer<typeof MeSchema>;
