import { createRoute } from '@hono/zod-openapi';
import { LoginBodySchema, RegisterBodySchema } from '../schemas/auth.js';
import { AuthResponseSchema } from '../schemas/user.js';
import { errorResponse, jsonResponse } from './_shared.js';

const AUTH_EXAMPLE = {
  token: 'eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...',
  user: { id: '7c9e6679-7425-40de-944b-e07fc1f90ae7', pseudo: 'gauthier', email: 'a@b.com' },
};

export const registerRoute = createRoute({
  method: 'post',
  path: '/auth/register',
  operationId: 'registerUser',
  tags: ['auth'],
  summary: 'Create an account. Public.',
  request: {
    body: { content: { 'application/json': { schema: RegisterBodySchema } }, required: true },
  },
  responses: {
    201: {
      description: 'Account created; the token is usable immediately.',
      content: { 'application/json': { schema: AuthResponseSchema, example: AUTH_EXAMPLE } },
    },
    409: errorResponse('EMAIL_TAKEN or PSEUDO_TAKEN'),
    422: errorResponse('VALIDATION_ERROR'),
  },
});

export const loginRoute = createRoute({
  method: 'post',
  path: '/auth/login',
  operationId: 'loginUser',
  tags: ['auth'],
  summary: 'Log in. Public.',
  request: {
    body: { content: { 'application/json': { schema: LoginBodySchema } }, required: true },
  },
  responses: {
    200: {
      description: 'Logged in.',
      content: { 'application/json': { schema: AuthResponseSchema, example: AUTH_EXAMPLE } },
    },
    // Same code and same message for a wrong password and an unknown email.
    401: errorResponse('INVALID_CREDENTIALS'),
    422: errorResponse('VALIDATION_ERROR'),
  },
});
