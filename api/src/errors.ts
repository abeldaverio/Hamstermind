import { z } from '@hono/zod-openapi';
import type { ContentfulStatusCode } from 'hono/utils/http-status';

/**
 * The frozen list of error codes. B (issue 4.4) maps these to Kotlin types and
 * C reuses that mapping, so adding one is a contract change: agree it with the
 * team first, then add it here.
 *
 * INTERNAL_ERROR is the only one never thrown on purpose. It exists because the
 * 500 handler has to answer in this same shape, and because an exhaustive
 * `when` on the Android side needs a case for it.
 */
export const ERROR_CODES = [
  'EMAIL_TAKEN',
  'PSEUDO_TAKEN',
  'INVALID_CREDENTIALS',
  'NO_PACK_AVAILABLE',
  'CARD_NOT_OWNED',
  'DUPLICATE_POSITION',
  'DUPLICATE_CARD',
  'VALIDATION_ERROR',
  'NOT_FOUND',
  'INTERNAL_ERROR',
] as const;

export type ErrorCode = (typeof ERROR_CODES)[number];

/** One status per code, so the same situation never comes back as two statuses. */
export const ERROR_STATUS: Record<ErrorCode, ContentfulStatusCode> = {
  EMAIL_TAKEN: 409,
  PSEUDO_TAKEN: 409,
  NO_PACK_AVAILABLE: 409,
  INVALID_CREDENTIALS: 401,
  VALIDATION_ERROR: 422,
  CARD_NOT_OWNED: 422,
  DUPLICATE_POSITION: 422,
  DUPLICATE_CARD: 422,
  NOT_FOUND: 404,
  INTERNAL_ERROR: 500,
};

const DEFAULT_MESSAGES: Record<ErrorCode, string> = {
  EMAIL_TAKEN: 'This email address is already registered.',
  PSEUDO_TAKEN: 'This pseudo is already taken.',
  // Deliberately identical for a wrong password and an unknown email: a
  // different message tells an attacker which accounts exist.
  INVALID_CREDENTIALS: 'Email or password is incorrect.',
  NO_PACK_AVAILABLE: 'No booster credit available yet.',
  CARD_NOT_OWNED: 'You do not own one of the cards you tried to display.',
  DUPLICATE_POSITION: 'Two slots cannot share the same position.',
  DUPLICATE_CARD: 'The same card cannot occupy two showcase positions.',
  VALIDATION_ERROR: 'The request body is invalid.',
  NOT_FOUND: 'Not found.',
  INTERNAL_ERROR: 'Internal server error.',
};

/**
 * The only error shape this API returns: `{ code, message }`. No `details`, no
 * `issues`, no stack. One shape to map on the client, at every status.
 */
export const ErrorSchema = z
  .object({
    code: z.enum(ERROR_CODES),
    message: z.string(),
  })
  .openapi('Error');

export class ApiError extends Error {
  readonly code: ErrorCode;
  readonly status: ContentfulStatusCode;

  constructor(code: ErrorCode, message?: string) {
    super(message ?? DEFAULT_MESSAGES[code]);
    this.name = 'ApiError';
    this.code = code;
    this.status = ERROR_STATUS[code];
  }
}

/**
 * Throw this from any handler. The status comes from ERROR_STATUS rather than
 * from the caller: passing both invites the same code going out as a 409 in one
 * route and a 422 in another.
 */
export function apiError(code: ErrorCode, message?: string): ApiError {
  return new ApiError(code, message);
}

/** The body for a given code, used by the error handlers and by the mock. */
export function errorBody(code: ErrorCode, message?: string) {
  return { code, message: message ?? DEFAULT_MESSAGES[code] };
}
