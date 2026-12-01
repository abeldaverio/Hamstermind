import { createRoute, z } from '@hono/zod-openapi';
import { HAMSTER_EXAMPLE, HamsterSchema } from '../schemas/hamster.js';
import { HamsterListQuerySchema, HamsterListSchema } from '../schemas/catalogue.js';
import { BEARER, errorResponse } from './_shared.js';

export const listHamstersRoute = createRoute({
  method: 'get',
  path: '/hamsters',
  operationId: 'listHamsters',
  tags: ['catalogue'],
  summary: 'The full catalogue, paginated and filterable.',
  security: BEARER,
  request: { query: HamsterListQuerySchema },
  responses: {
    200: {
      description: 'A page of cards.',
      content: {
        'application/json': {
          schema: HamsterListSchema,
          example: { items: [HAMSTER_EXAMPLE], page: 1, page_size: 50, total: 280 },
        },
      },
    },
    401: errorResponse('Missing or invalid token'),
    422: errorResponse('VALIDATION_ERROR: page_size above 100, unknown rarity'),
  },
});

export const getHamsterRoute = createRoute({
  method: 'get',
  path: '/hamsters/{id}',
  operationId: 'getHamster',
  tags: ['catalogue'],
  summary: 'One card.',
  security: BEARER,
  request: { params: z.object({ id: z.uuid() }) },
  responses: {
    200: {
      description: 'The card.',
      content: { 'application/json': { schema: HamsterSchema, example: HAMSTER_EXAMPLE } },
    },
    401: errorResponse('Missing or invalid token'),
    404: errorResponse('NOT_FOUND'),
    422: errorResponse('VALIDATION_ERROR: the id is not a UUID'),
  },
});
