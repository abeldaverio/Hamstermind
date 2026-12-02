import { swaggerUI } from '@hono/swagger-ui';
import { OpenAPIHono } from '@hono/zod-openapi';
import { sql } from 'kysely';
import { db } from './db.js';
import { ApiError, errorBody } from './errors.js';
import { env } from './env.js';
import { mountHandlers } from './handlers/index.js';
import { auth, type AppEnv } from './middleware/auth.js';
import { mountMock } from './mock/handlers.js';
import { ALL_ROUTES } from './routes/index.js';

/**
 * Builds an app wired with the single error format.
 *
 * Exported as a factory rather than a ready-made instance so the tests can
 * mount throwaway routes on an app that behaves exactly like the real one.
 */
export type CreateAppOptions = {
  /** Serve fixtures instead of reaching Postgres. Defaults to env.MOCK. */
  mock?: boolean;
};

export function createApp(options: CreateAppOptions = {}) {
  const mock = options.mock ?? env.MOCK;
  const app = new OpenAPIHono<AppEnv>({
    /**
     * Without this hook, @hono/zod-openapi answers validation failures in its
     * own shape, and the API ends up with two error formats: the normalised one
     * for business errors, zod's for validation. That is precisely what this
     * must prevent.
     */
    defaultHook: (result, c) => {
      if (!result.success) {
        const detail = result.error.issues
          .map((issue) => `${issue.path.join('.') || 'body'}: ${issue.message}`)
          .join('; ');
        return c.json(errorBody('VALIDATION_ERROR', detail || undefined), 422);
      }
      return undefined;
    },
  });

  /** Hono's default 404 is plain text, which would be a second error format. */
  app.notFound((c) => c.json(errorBody('NOT_FOUND'), 404));

  app.onError((err, c) => {
    if (err instanceof ApiError) {
      return c.json(errorBody(err.code, err.message), err.status);
    }
    // Never forward the exception message: a Postgres error carries the SQL and
    // sometimes the values. Log it here, return something generic.
    console.error('unhandled error:', err);
    return c.json(errorBody('INTERNAL_ERROR'), 500);
  });

  // ── authentication ──────────────────────────────────────────────────────
  //
  // Registered on '*' BEFORE every route, so anything mounted later is
  // protected by default and the public routes are the explicit exception
  // (src/middleware/auth.ts). The mock is no exception: B has to exercise the
  // interceptor against it, and the token the mock hands out is really signed.
  //
  // Consequence worth knowing: an unknown path requested WITHOUT a token
  // answers 401, not 404, because the middleware runs before routing resolves.
  // With a valid token the same path answers 404 NOT_FOUND as documented.
  app.use('*', auth);

  // Liveness: touches nothing, so it answers even with Postgres down. This is
  // what tells "the API is up" apart from "the API cannot reach the database".
  app.get('/health', (c) => c.json({ status: 'ok' }));

  // Readiness: proves the Kysely pool actually reaches Postgres.
  app.get('/health/db', async (c) => {
    try {
      await sql`select 1`.execute(db);
      return c.json({ status: 'ok', database: 'reachable' });
    } catch (err) {
      console.error('database healthcheck failed:', err);
      return c.json({ status: 'error', database: 'unreachable' }, 503);
    }
  });

  // ── the contract ────────────────────────────────────────────────────────
  //
  // The security scheme is attached per route in the definitions, never here as
  // a global: GET /users/{pseudo} is public, and a global scheme would make the
  // generated client demand a token to view a public profile.
  app.openAPIRegistry.registerComponent('securitySchemes', 'bearerAuth', {
    type: 'http',
    scheme: 'bearer',
    bearerFormat: 'JWT',
  });

  if (mock) {
    // app.openapi() registers each path in the document itself, so the explicit
    // registration below must not also run or every path would be declared twice.
    console.warn(
      '⚠️  MOCK MODE: serving fixtures. Postgres is never queried. Do not read anything into the data.',
    );
    mountMock(app);
  } else {
    // Issue 3.4 declared the 12 routes in the spec with NO implementation: that
    // document is the contract B and C code against. EPIC-4 to EPIC-7 replace
    // the declarations with real handlers one ticket at a time.
    //
    // mountHandlers returns the routes it implemented — `app.openapi()` already
    // puts those in the document — so only the rest are registered by hand
    // here. Registering one twice would declare the path twice.
    //
    // A route that is still declaration-only answers 404 NOT_FOUND in the
    // standard error shape.
    const implemented = mountHandlers(app);
    for (const route of ALL_ROUTES) {
      if (!implemented.has(route)) app.openAPIRegistry.registerPath(route);
    }
  }

  app.doc31('/openapi.json', {
    openapi: '3.1.0',
    info: {
      title: 'Hamstermind API',
      version: '1.0.0',
      description:
        'Gacha collection of hamster memes by @almarts27. Rarity is derived from the real ' +
        'Instagram like count of each post. All dates are ISO 8601 UTC. Every error, at every ' +
        'status, is { code, message } — see the Error component.',
    },
    servers: [
      { url: 'http://localhost:3000', description: 'local' },
      { url: 'http://10.0.2.2:3000', description: 'from the Android emulator (not localhost)' },
    ],
  });

  app.get('/docs', swaggerUI({ url: '/openapi.json' }));

  return app;
}

export type App = ReturnType<typeof createApp>;
