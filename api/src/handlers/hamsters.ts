import type { App } from '../app.js';
import { type HamsterFilters, listHamsters } from '../catalogue/hamsters.js';
import { db } from '../db.js';
import { listHamstersRoute } from '../routes/hamsters.js';

/**
 * `GET /hamsters` (6.1) — the paginated catalogue.
 *
 * The query parameters are validated and defaulted by the frozen schema
 * (`HamsterListQuerySchema`), including the `page_size <= 100` cap: the bound
 * lives in the spec so the client can SEE it, and an unbounded page would ship
 * several hundred kilobytes to Android and fire 280 simultaneous image loads.
 */
export function mountCatalogueHandlers(app: App): void {
  app.openapi(listHamstersRoute, async (c) => {
    const { rarity, tag, page, page_size } = c.req.valid('query');

    // Built key by key, not `{ rarity, tag }`: under
    // `exactOptionalPropertyTypes` an explicit `undefined` is not the same as
    // an absent key, and "filter on undefined" is how a WHERE clause ends up
    // matching nothing at all.
    const filters: HamsterFilters = {};
    if (rarity !== undefined) filters.rarity = rarity;
    if (tag !== undefined) filters.tag = tag;

    const { items, total } = await listHamsters(db, filters, page, page_size);

    // A page past the end is an empty list, not a 404: the Android infinite
    // scroll stops on `items.length === 0` and would treat an error as a
    // network failure.
    return c.json({ items, page, page_size, total }, 200);
  });
}
