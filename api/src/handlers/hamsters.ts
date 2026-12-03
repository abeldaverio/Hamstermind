import type { App } from '../app.js';
import { type HamsterFilters, findHamsterById, listHamsters } from '../catalogue/hamsters.js';
import { db } from '../db.js';
import { apiError } from '../errors.js';
import { getHamsterRoute, listHamstersRoute } from '../routes/hamsters.js';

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

  /**
   * Mounted AFTER the list, deliberately. With the parameterised route first,
   * a loosely constrained `{id}` can swallow `/hamsters` itself — here `id` is
   * a UUID so it could not, but the ordering costs nothing and the next
   * parameterised route may not be so strict.
   */
  app.openapi(getHamsterRoute, async (c) => {
    // A malformed id is a 422 from the schema, never a 500 from Postgres
    // rejecting the cast.
    const hamster = await findHamsterById(db, c.req.valid('param').id);
    if (hamster === undefined) throw apiError('NOT_FOUND');

    return c.json(hamster, 200);
  });
}
