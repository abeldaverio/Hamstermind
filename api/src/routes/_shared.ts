import type { z } from '@hono/zod-openapi';
import { ErrorSchema } from '../errors.js';

/** Every documented error response references the single Error component. */
export const errorResponse = (description: string) => ({
  description,
  content: { 'application/json': { schema: ErrorSchema } },
});

export const jsonResponse = <T extends z.ZodType>(schema: T, description: string) => ({
  description,
  content: { 'application/json': { schema } },
});

/**
 * Attached route by route, never globally: GET /users/{pseudo} is public, and a
 * global security scheme would make B generate a client that demands a token to
 * view a public profile.
 */
export const BEARER = [{ bearerAuth: [] }];
