import { serve } from '@hono/node-server';
import { Hono } from 'hono';
import { sql } from 'kysely';
import { db } from './db.js';
import { env } from './env.js';

const app = new Hono();

/**
 * Liveness. Deliberately touches nothing: it must answer even when Postgres is
 * down, so that "the API is up" can be told apart from "the API cannot reach
 * the database". The dockerised healthcheck in issue 3.7 points here.
 */
app.get('/health', (c) => c.json({ status: 'ok' }));

/** Readiness: proves the Kysely pool actually reaches the database. */
app.get('/health/db', async (c) => {
  try {
    await sql`select 1`.execute(db);
    return c.json({ status: 'ok', database: 'reachable' });
  } catch (err) {
    console.error('database healthcheck failed:', err);
    return c.json({ status: 'error', database: 'unreachable' }, 503);
  }
});

if (env.NODE_ENV !== 'test') {
  serve({ fetch: app.fetch, port: env.PORT }, (info) => {
    console.log(`hamstermind-api listening on http://localhost:${info.port}`);
  });
}

// Exported so vitest can drive routes through app.request() without binding a port.
export { app };
