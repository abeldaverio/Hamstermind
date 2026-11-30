import { createRoute } from '@hono/zod-openapi';
import { DeleteMeBodySchema, MeSchema, PatchMeBodySchema } from '../schemas/me.js';
import { BEARER, errorResponse, jsonResponse } from './_shared.js';

const ME_EXAMPLE = {
  id: '7c9e6679-7425-40de-944b-e07fc1f90ae7',
  pseudo: 'gauthier',
  email: 'a@b.com',
  pack_credit: 3,
  next_pack_in_seconds: 412,
  showcase_title: 'My legendaries',
  completion: {
    owned: 120,
    total: 280,
    percent: 42.9,
    // The four totals MUST sum to `total` and the four `owned` to `owned`:
    // B and C read this example to build the completion UI, and an example whose
    // parts do not add up to the whole produces a "why is my percentage wrong"
    // bug that looks like a backend fault.
    by_rarity: {
      common: { owned: 78, total: 145 },
      rare: { owned: 30, total: 86 },
      'ultra-rare': { owned: 10, total: 39 },
      legendary: { owned: 2, total: 10 },
    },
  },
};

export const getMeRoute = createRoute({
  method: 'get',
  path: '/me',
  operationId: 'getMe',
  tags: ['me'],
  summary: 'The authenticated profile, with full completion.',
  security: BEARER,
  responses: {
    200: {
      description: 'The profile. Read-only: this endpoint never writes, even though it applies the accrual to compute pack_credit.',
      content: { 'application/json': { schema: MeSchema, example: ME_EXAMPLE } },
    },
    401: errorResponse('Missing or invalid token'),
  },
});

export const updateMeRoute = createRoute({
  method: 'patch',
  path: '/me',
  operationId: 'updateMe',
  tags: ['me'],
  summary: 'Edit your own account. Only five fields are writable.',
  security: BEARER,
  request: {
    body: { content: { 'application/json': { schema: PatchMeBodySchema } }, required: true },
  },
  responses: {
    200: {
      description: 'Updated; same shape as GET /me.',
      content: { 'application/json': { schema: MeSchema, example: ME_EXAMPLE } },
    },
    401: errorResponse('INVALID_CREDENTIALS on a wrong current_password, or missing token'),
    409: errorResponse('EMAIL_TAKEN or PSEUDO_TAKEN'),
    422: errorResponse('VALIDATION_ERROR: empty body, or new_password without current_password'),
  },
});

export const deleteMeRoute = createRoute({
  method: 'delete',
  path: '/me',
  operationId: 'deleteMe',
  tags: ['me'],
  summary: 'Delete your own account. Cascades the whole collection.',
  security: BEARER,
  request: {
    body: { content: { 'application/json': { schema: DeleteMeBodySchema } }, required: true },
  },
  responses: {
    204: { description: 'Deleted. No body. The token stays validly signed but now points at nobody, so any later call returns 401.' },
    401: errorResponse('INVALID_CREDENTIALS or missing token'),
    422: errorResponse('VALIDATION_ERROR'),
  },
});
