import type { App } from '../app.js';
import type { ALL_ROUTES } from '../routes/index.js';
import {
  deleteMeRoute,
  getCollectionRoute,
  getHamsterRoute,
  getMeRoute,
  listHamstersRoute,
  clearShowcaseSlotRoute,
  loginRoute,
  openPackRoute,
  replaceShowcaseRoute,
  registerRoute,
  updateMeRoute,
} from '../routes/index.js';
import { mountAuthHandlers } from './auth.js';
import { mountCollectionHandlers } from './collection.js';
import { mountCatalogueHandlers } from './hamsters.js';
import { mountMeHandlers } from './me.js';
import { mountPackHandlers } from './packs.js';
import { mountShowcaseHandlers } from './showcase.js';

type Route = (typeof ALL_ROUTES)[number];

/**
 * Mounts every endpoint that has a real implementation, and returns exactly
 * which ones those are.
 *
 * Issue 3.4 declared all 12 routes in the OpenAPI document with no handler, so
 * the document is complete while the API is not. EPIC-4 to EPIC-7 replace them
 * one ticket at a time, and the caller needs to know which routes are still
 * declaration-only so it can register THOSE in the document by hand —
 * `app.openapi()` already registers the ones mounted here, and registering a
 * path twice declares it twice.
 *
 * So: add the route here when its handler lands, and the document stays
 * identical either way. The test for that is tests/openapi.test.ts, which
 * counts the 12 paths without caring whether they answer.
 */
export function mountHandlers(app: App): ReadonlySet<Route> {
  mountAuthHandlers(app);
  mountMeHandlers(app);
  mountPackHandlers(app);
  mountCatalogueHandlers(app);
  mountCollectionHandlers(app);
  mountShowcaseHandlers(app);

  return new Set<Route>([
    registerRoute,
    loginRoute,
    getMeRoute,
    updateMeRoute,
    deleteMeRoute,
    openPackRoute,
    listHamstersRoute,
    getHamsterRoute,
    getCollectionRoute,
    replaceShowcaseRoute,
    clearShowcaseSlotRoute,
  ]);
}
