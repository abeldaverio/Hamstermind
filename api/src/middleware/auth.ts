import { createMiddleware } from 'hono/factory';
import { apiError } from '../errors.js';
import { verifyToken, type AuthUser } from '../auth/token.js';

/**
 * The context shape the app is built with, so `c.get('user')` is typed
 * `AuthUser` in every handler of EPIC-4 through EPIC-7 rather than `any`.
 */
export type AppEnv = {
  Variables: {
    user: AuthUser;
  };
};

type PublicRule = {
  methods: readonly string[];
  test: (path: string) => boolean;
};

const exact = (p: string) => (path: string) => path === p;
/** `/docs` and anything under it — Swagger UI fetches its own assets. */
const under = (p: string) => (path: string) => path === p || path.startsWith(`${p}/`);

/**
 * The allowlist. Everything not matched here needs a valid token.
 *
 * Deny by default, rather than listing the protected prefixes: an endpoint
 * added in a later epic is then protected the moment it is mounted. The reverse
 * — listing `/me`, `/hamsters`, ... — means a new route is public until someone
 * remembers to add it, and an unprotected endpoint reading a user id from the
 * request lets anyone open anyone else's packs.
 *
 * The method is part of the rule: `POST /auth/login` is public, a hypothetical
 * `GET /auth/login` is not.
 */
export const PUBLIC_ROUTES: readonly PublicRule[] = [
  { methods: ['POST'], test: exact('/auth/register') },
  { methods: ['POST'], test: exact('/auth/login') },
  // The only public route with a path parameter, and the reason the OpenAPI
  // security scheme is attached per route instead of globally.
  { methods: ['GET'], test: (p) => /^\/users\/[^/]+$/.test(p) },
  { methods: ['GET'], test: exact('/health') },
  { methods: ['GET'], test: exact('/health/db') },
  { methods: ['GET'], test: exact('/openapi.json') },
  { methods: ['GET'], test: under('/docs') },
  { methods: ['GET'], test: under('/static') },
];

export function isPublic(method: string, path: string): boolean {
  const m = method.toUpperCase();
  return PUBLIC_ROUTES.some((rule) => rule.methods.includes(m) && rule.test(path));
}

/**
 * `Bearer <token>`, case-insensitive on the scheme.
 *
 * RFC 7235 makes the auth scheme case-insensitive, so `bearer abc` is accepted:
 * rejecting it would be a 401 that no client log explains. The token itself is
 * taken verbatim.
 */
const BEARER = /^bearer[ \t]+(\S+)$/i;

export const auth = createMiddleware<AppEnv>(async (c, next) => {
  if (isPublic(c.req.method, c.req.path)) {
    return next();
  }

  const header = c.req.header('authorization');
  if (header === undefined) {
    throw apiError('INVALID_CREDENTIALS', 'Missing Authorization header.');
  }

  const match = BEARER.exec(header.trim());
  if (match === null) {
    throw apiError('INVALID_CREDENTIALS', 'Authorization must be "Bearer <token>".');
  }

  c.set('user', await verifyToken(match[1]!));
  return next();
});
