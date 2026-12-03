import type { App } from '../app.js';
import { clearShowcaseSlotRoute, replaceShowcaseRoute } from '../routes/showcase.js';
import { clearShowcaseSlot, replaceShowcase } from '../showcase/replace.js';

/**
 * The showcase write endpoints (7.1, 7.8).
 *
 * Both are thin: the ownership checks, the transaction and the score all live
 * in `src/showcase/replace.ts`, because `GET /users/{pseudo}` (7.3) reads the
 * same showcase and must not grow its own copy.
 */
export function mountShowcaseHandlers(app: App): void {
  app.openapi(replaceShowcaseRoute, async (c) =>
    c.json(await replaceShowcase(c.get('user').id, c.req.valid('json')), 200),
  );

  app.openapi(clearShowcaseSlotRoute, async (c) => {
    // The position is validated as an integer in 1..9 by the schema, so
    // `/me/showcase/abc` and `/me/showcase/99` are 422s before any query. The
    // CHECK in the database is a safety net, not the validation — reaching it
    // would be a 500 where the contract promises a 422.
    await clearShowcaseSlot(c.get('user').id, c.req.valid('param').position);

    // 204, no body: the client refetches the showcase. See the README.
    return c.body(null, 204);
  });
}
