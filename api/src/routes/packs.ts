import { createRoute } from '@hono/zod-openapi';
import { PackOpeningSchema } from '../schemas/catalogue.js';
import { BEARER, errorResponse } from './_shared.js';

/**
 * Deliberately declared with no request body. A POST with a mandatory body,
 * even an empty one, forces Retrofit to send something for nothing.
 */
export const openPackRoute = createRoute({
  method: 'post',
  path: '/me/packs/open',
  operationId: 'openPack',
  tags: ['packs'],
  summary: 'Open a booster: spends one credit, draws 5 cards.',
  security: BEARER,
  responses: {
    200: {
      description: 'Pack opened. Always 5 cards, duplicates possible within one pack.',
      content: { 'application/json': { schema: PackOpeningSchema } },
    },
    401: errorResponse('Missing or invalid token'),
    409: errorResponse('NO_PACK_AVAILABLE: no credit yet'),
  },
});
