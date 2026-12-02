import { createRoute, z } from '@hono/zod-openapi';
import { PseudoSchema } from '../schemas/identity.js';
import { PublicProfileSchema, SHOWCASE_EXAMPLE } from '../schemas/showcase.js';
import { errorResponse } from './_shared.js';

/**
 * The only public route with a path parameter, and the reason the security
 * scheme is attached route by route rather than globally.
 */
export const getPublicProfileRoute = createRoute({
  method: 'get',
  path: '/users/{pseudo}',
  operationId: 'getPublicProfile',
  tags: ['users'],
  summary: "Another player's public profile and showcase. No auth.",
  // The same PseudoSchema as registration, so a value this parameter accepts
  // is always a value that could have been registered: a 404 here means "no
  // such player", never "that pseudo was never storable in the first place".
  request: { params: z.object({ pseudo: PseudoSchema }) },
  responses: {
    200: {
      description: 'The public profile. Read-only: nobody edits another player’s showcase.',
      content: {
        'application/json': {
          schema: PublicProfileSchema,
          example: {
            pseudo: 'gauthier',
            created_at: '2026-11-01T12:00:00Z',
            completion_percent: 41.7,
            showcase: SHOWCASE_EXAMPLE,
          },
        },
      },
    },
    404: errorResponse('NOT_FOUND: unknown pseudo'),
    422: errorResponse('VALIDATION_ERROR'),
  },
});
