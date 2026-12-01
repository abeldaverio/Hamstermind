import { registerRoute, loginRoute } from './auth.js';
import { getCollectionRoute } from './collection.js';
import { getHamsterRoute, listHamstersRoute } from './hamsters.js';
import { deleteMeRoute, getMeRoute, updateMeRoute } from './me.js';
import { openPackRoute } from './packs.js';
import { clearShowcaseSlotRoute, replaceShowcaseRoute } from './showcase.js';
import { getPublicProfileRoute } from './users.js';

/**
 * The 12 endpoints of the frozen contract, in contract order.
 *
 * Nothing else belongs here: no currency, no trading, no duelling. Those are
 * out of scope and must not appear in the spec, or B and C will build screens
 * for them.
 */
export const ALL_ROUTES = [
  registerRoute,
  loginRoute,
  getMeRoute,
  updateMeRoute,
  deleteMeRoute,
  listHamstersRoute,
  getHamsterRoute,
  getCollectionRoute,
  openPackRoute,
  replaceShowcaseRoute,
  clearShowcaseSlotRoute,
  getPublicProfileRoute,
] as const;

export {
  registerRoute,
  loginRoute,
  getMeRoute,
  updateMeRoute,
  deleteMeRoute,
  listHamstersRoute,
  getHamsterRoute,
  getCollectionRoute,
  openPackRoute,
  replaceShowcaseRoute,
  clearShowcaseSlotRoute,
  getPublicProfileRoute,
};
