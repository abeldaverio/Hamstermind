import type { App } from '../app.js';
import { openPack } from '../packs/open-pack.js';
import { openPackRoute } from '../routes/packs.js';

/**
 * `POST /me/packs/open` (5.3). The whole endpoint is one call: everything that
 * matters — the row lock, the accrual, the draw, the upserts, the history —
 * lives in `openPack`, inside a single transaction.
 *
 * The 409 is thrown from in there by `apiError('NO_PACK_AVAILABLE')`, which
 * rolls the transaction back on its way out and is turned into the frozen
 * `{ code, message }` body by the app's error handler.
 */
export function mountPackHandlers(app: App): void {
  app.openapi(openPackRoute, async (c) => c.json(await openPack(c.get('user').id), 200));
}
