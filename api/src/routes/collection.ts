import { createRoute } from '@hono/zod-openapi';
import { CollectionQuerySchema, CollectionSchema } from '../schemas/catalogue.js';
import { HAMSTER_EXAMPLE } from '../schemas/hamster.js';
import { BEARER, errorResponse } from './_shared.js';

export const getCollectionRoute = createRoute({
  method: 'get',
  path: '/me/collection',
  operationId: 'getCollection',
  tags: ['me'],
  summary: 'The cards the player owns, with duplicate counts.',
  security: BEARER,
  request: { query: CollectionQuerySchema },
  responses: {
    200: {
      description: 'The inventory. amount is the number of copies owned, always >= 1.',
      content: {
        'application/json': {
          schema: CollectionSchema,
          example: {
            items: [
              { hamster: HAMSTER_EXAMPLE, amount: 7, first_obtained_at: '2026-11-26T08:00:00Z' },
            ],
            total_owned: 120,
            total_cards: 280,
          },
        },
      },
    },
    401: errorResponse('Missing or invalid token'),
    422: errorResponse('VALIDATION_ERROR: unknown sort value'),
  },
});
