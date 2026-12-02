import { z } from '@hono/zod-openapi';
import { EmailSchema, PseudoSchema } from './identity.js';

export const RegisterBodySchema = z
  .object({
    email: EmailSchema,
    pseudo: PseudoSchema,
    // No complexity rule: out of scope, and a rule the user has to guess at is
    // worse than a length floor. `max` keeps a 10 MB body from reaching argon2,
    // which would hash it.
    password: z.string().min(8).max(200),
  })
  .openapi('RegisterBody', {
    example: { email: 'a@b.com', pseudo: 'gauthier', password: 'correct horse battery' },
  });

export const LoginBodySchema = z
  .object({
    // Deliberately NOT PseudoSchema-strict and not length-bounded beyond the
    // column: login must accept whatever an existing row holds, even if the
    // rules tightened since that account was created.
    email: EmailSchema,
    password: z.string().min(1),
  })
  .openapi('LoginBody', {
    example: { email: 'a@b.com', password: 'correct horse battery' },
  });
