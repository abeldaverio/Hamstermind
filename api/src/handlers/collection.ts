import type { App } from '../app.js';
import { listCollection } from '../catalogue/collection.js';
import type { HamsterFilters } from '../catalogue/hamsters.js';
import { db } from '../db.js';
import { getCollectionRoute } from '../routes/collection.js';

/**
 * `GET /me/collection` (6.3) — the player's inventory.
 *
 * The user id comes from the verified token, never from the query string: a
 * `?user_id=` here would be a complete leak of every player's collection.
 */
export function mountCollectionHandlers(app: App): void {
  app.openapi(getCollectionRoute, async (c) => {
    const { rarity, tag, sort } = c.req.valid('query');

    // Key by key: under `exactOptionalPropertyTypes` an explicit `undefined` is
    // not an absent key, and filtering on `undefined` matches nothing at all.
    const filters: HamsterFilters = {};
    if (rarity !== undefined) filters.rarity = rarity;
    if (tag !== undefined) filters.tag = tag;

    return c.json(await listCollection(db, c.get('user').id, filters, sort), 200);
  });
}
