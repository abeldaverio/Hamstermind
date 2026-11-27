import { serve } from '@hono/node-server';
import { createApp } from './app.js';
import { env } from './env.js';

export const app = createApp();

if (env.NODE_ENV !== 'test') {
  serve({ fetch: app.fetch, port: env.PORT }, (info) => {
    console.log(`hamstermind-api listening on http://localhost:${info.port}`);
  });
}
