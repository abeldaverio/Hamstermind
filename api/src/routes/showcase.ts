import { createRoute } from '@hono/zod-openapi';
import {
  SHOWCASE_EXAMPLE,
  ShowcasePositionParamSchema,
  ShowcasePutBodySchema,
  ShowcaseSchema,
} from '../schemas/showcase.js';
import { BEARER, errorResponse } from './_shared.js';

/**
 * Replaces the whole showcase at once: idempotent, testable in a single
 * request, and no inconsistent intermediate state on the app side. A position
 * absent from the array becomes empty.
 */
export const replaceShowcaseRoute = createRoute({
  method: 'put',
  path: '/me/showcase',
  operationId: 'replaceShowcase',
  tags: ['showcase'],
  summary: 'Replace the entire showcase. The player picks among the cards they own.',
  security: BEARER,
  request: {
    body: { content: { 'application/json': { schema: ShowcasePutBodySchema } }, required: true },
  },
  responses: {
    200: {
      description: 'The new showcase, slots sorted by ascending position.',
      content: { 'application/json': { schema: ShowcaseSchema, example: SHOWCASE_EXAMPLE } },
    },
    401: errorResponse('Missing or invalid token'),
    422: errorResponse('CARD_NOT_OWNED, DUPLICATE_POSITION or DUPLICATE_CARD'),
  },
});

export const clearShowcaseSlotRoute = createRoute({
  method: 'delete',
  path: '/me/showcase/{position}',
  operationId: 'clearShowcaseSlot',
  tags: ['showcase'],
  summary: 'Empty one slot. The card stays in the collection.',
  security: BEARER,
  request: { params: ShowcasePositionParamSchema },
  responses: {
    204: { description: 'Slot emptied. No body. The card remains owned.' },
    401: errorResponse('Missing or invalid token'),
    404: errorResponse('NOT_FOUND: that position is already empty'),
    422: errorResponse('VALIDATION_ERROR: position outside 1..9'),
  },
});
