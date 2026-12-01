import { z } from '@hono/zod-openapi';

export const RegisterBodySchema = z
  .object({
    email: z.email(),
    pseudo: z.string().min(3).max(255),
    password: z.string().min(8).max(200),
  })
  .openapi('RegisterBody', {
    example: { email: 'a@b.com', pseudo: 'gauthier', password: 'correct horse battery' },
  });

export const LoginBodySchema = z
  .object({
    email: z.email(),
    password: z.string().min(1),
  })
  .openapi('LoginBody', {
    example: { email: 'a@b.com', password: 'correct horse battery' },
  });
