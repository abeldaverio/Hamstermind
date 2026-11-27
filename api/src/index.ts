import { serve } from '@hono/node-server';
import { Hono } from 'hono';

const app = new Hono();

/**
 * Smoke-test target. Stays dependency-free on purpose: it must answer even
 * when the database is down, so it can tell "the API is up" apart from
 * "the API cannot reach Postgres". The dockerised healthcheck in issue 3.7
 * points here.
 */
app.get('/health', (c) => c.json({ status: 'ok' }));

// Validation of the environment variables moves into src/env.ts in issue 3.2.
const port = Number(process.env.PORT ?? 3000);

serve({ fetch: app.fetch, port }, (info) => {
  console.log(`hamstermind-api listening on http://localhost:${info.port}`);
});

// Exported so vitest can call routes through app.request() without binding a port.
export { app };
