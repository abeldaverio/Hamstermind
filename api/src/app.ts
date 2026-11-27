import { OpenAPIHono } from '@hono/zod-openapi';
import { sql } from 'kysely';
import { db } from './db.js';
import { ApiError, errorBody } from './errors.js';

/**
 * Builds an app wired with the single error format.
 *
 * Exported as a factory rather than a ready-made instance so the tests can
 * mount throwaway routes on an app that behaves exactly like the real one.
 */
export function createApp() {
  const app = new OpenAPIHono({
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

  return app;
}

export type App = ReturnType<typeof createApp>;
