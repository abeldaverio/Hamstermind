import type { App } from '../app.js';
import { getPublicProfileRoute } from '../routes/users.js';
import { getPublicProfile } from '../showcase/profile.js';

/**
 * `GET /users/{pseudo}` (7.3) — the only public route with a path parameter.
 *
 * Public means the auth middleware's allowlist matches it
 * (`PUBLIC_ROUTES` in `src/middleware/auth.ts`); if that rule ever breaks, this
 * answers 401 and the bug is INVISIBLE from Android, which always sends its
 * token. `tests/users-public.test.ts` calls it with no headers at all.
 */
export function mountUserHandlers(app: App): void {
  app.openapi(getPublicProfileRoute, async (c) =>
    c.json(await getPublicProfile(c.req.valid('param').pseudo), 200),
  );
}
