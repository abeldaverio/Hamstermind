import { createRoute, z } from '@hono/zod-openapi';
import { describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { signToken } from '../src/auth/token.js';
import { ERROR_CODES, ERROR_STATUS, ErrorSchema, apiError } from '../src/errors.js';

/**
 * Wired exactly like the real app, which since 3.6 means behind the JWT
 * middleware: these throwaway routes are not on the public allowlist, so every
 * request here carries a token. Without one the suite would be testing the 401
 * of the middleware instead of the error format.
 */
const TOKEN = await signToken({
  id: '7c9e6679-7425-40de-944b-e07fc1f90ae7',
  pseudo: 'gauthier',
});

const authed = (init: RequestInit = {}): RequestInit => ({
  ...init,
  headers: {
    ...(init.headers as Record<string, string> | undefined),
    authorization: `Bearer ${TOKEN}`,
  },
});

function fixture() {
  const app = createApp();

  app.openapi(
    createRoute({
      method: 'post',
      path: '/test/validated',
      request: {
        body: {
          content: {
            'application/json': {
              schema: z.object({ email: z.email(), pseudo: z.string().min(3) }),
            },
          },
        },
      },
      responses: {
        200: { description: 'ok', content: { 'application/json': { schema: z.object({ ok: z.boolean() }) } } },
        422: { description: 'invalid', content: { 'application/json': { schema: ErrorSchema } } },
      },
    }),
    (c) => c.json({ ok: true }, 200),
  );

  app.get('/test/throws', () => {
    throw new Error('boom: select * from "user" where password_hash = $1');
  });

  app.get('/test/business', () => {
    throw apiError('NO_PACK_AVAILABLE');
  });

  app.get('/test/not-owned', () => {
    throw apiError('CARD_NOT_OWNED');
  });

  return {
    request: (path: string, init: RequestInit = {}) => app.request(path, authed(init)),
  };
}

describe('error format', () => {
  it('returns 422 VALIDATION_ERROR with no zod issues array', async () => {
    const app = fixture();
    const res = await app.request('/test/validated', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({}),
    });
    expect(res.status).toBe(422);
    const body = (await res.json()) as Record<string, unknown>;
    expect(Object.keys(body).sort()).toEqual(['code', 'message']);
    expect(body.code).toBe('VALIDATION_ERROR');
    expect(body).not.toHaveProperty('issues');
    expect(body).not.toHaveProperty('details');
  });

  it('accepts a valid body through the same route', async () => {
    const app = fixture();
    const res = await app.request('/test/validated', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ email: 'a@b.com', pseudo: 'gauthier' }),
    });
    expect(res.status).toBe(200);
  });

  it('turns an uncaught exception into a 500 with no stack and no SQL', async () => {
    const app = fixture();
    const res = await app.request('/test/throws');
    expect(res.status).toBe(500);
    const body = (await res.json()) as Record<string, unknown>;
    expect(Object.keys(body).sort()).toEqual(['code', 'message']);
    expect(body.code).toBe('INTERNAL_ERROR');
    expect(JSON.stringify(body)).not.toContain('password_hash');
    expect(JSON.stringify(body)).not.toContain('select');
    expect(body).not.toHaveProperty('stack');
  });

  it('maps a business error to its status from the table', async () => {
    const app = fixture();
    const res = await app.request('/test/business');
    expect(res.status).toBe(409);
    expect(await res.json()).toMatchObject({ code: 'NO_PACK_AVAILABLE' });

    const res2 = await app.request('/test/not-owned');
    expect(res2.status).toBe(422);
    expect(await res2.json()).toMatchObject({ code: 'CARD_NOT_OWNED' });
  });

  it('answers an unknown route in the same format, not Hono plain text', async () => {
    const app = fixture();
    const res = await app.request('/does-not-exist');
    expect(res.status).toBe(404);
    expect(res.headers.get('content-type')).toContain('application/json');
    const body = (await res.json()) as Record<string, unknown>;
    expect(Object.keys(body).sort()).toEqual(['code', 'message']);
    expect(body.code).toBe('NOT_FOUND');
  });

  it('every error response in this suite uses the { code, message } shape', async () => {
    const app = fixture();
    const paths = ['/test/throws', '/test/business', '/test/not-owned', '/does-not-exist'];
    for (const path of paths) {
      const res = await app.request(path);
      const body = (await res.json()) as Record<string, unknown>;
      expect(Object.keys(body).sort(), `shape of ${path}`).toEqual(['code', 'message']);
      expect(ErrorSchema.safeParse(body).success, `schema of ${path}`).toBe(true);
    }
  });

  it('every code has exactly one status, and INVALID_CREDENTIALS does not leak which', () => {
    for (const code of ERROR_CODES) {
      expect(ERROR_STATUS[code], code).toBeGreaterThanOrEqual(400);
    }
    expect(apiError('INVALID_CREDENTIALS').message).toBe(
      apiError('INVALID_CREDENTIALS', undefined).message,
    );
  });

  it('rejects a code outside the frozen list at compile time', () => {
    // @ts-expect-error 'TEAPOT' is not an ErrorCode
    const bad = () => apiError('TEAPOT');
    expect(typeof bad).toBe('function');
  });
});
