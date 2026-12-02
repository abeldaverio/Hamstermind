import type { Executor } from '../packs/cards.js';
import type { Hamster } from '../schemas/hamster.js';

/**
 * Database row -> the `Hamster` of the frozen contract.
 *
 * It lives here rather than in a handler because three endpoints need it:
 * `POST /me/packs/open` (5.3), `GET /hamsters` (6.1) and `GET /me/collection`
 * (6.3). Two columns are RENAMED on the way out — `url` -> `image_url`,
 * `source` -> `source_url` — and getting that mapping wrong in one endpoint
 * only is the kind of bug B finds at 2 a.m.
 */

type HamsterRow = {
  id: string;
  name: string;
  description: string;
  artist: string;
  url: string;
  source: string;
  rarity: string | null;
  likes: number | null;
};

export function toHamster(row: HamsterRow): Hamster {
  if (row.rarity === null) {
    // The contract declares `rarity` non-nullable, and the column is nullable
    // because EPIC-1 fills it in a second pass. A card without one cannot be
    // drawn (the draw selects BY rarity), so reaching this means the catalogue
    // was seeded without its derivation step.
    throw new Error(`hamster ${row.id} has no rarity: the catalogue is incomplete`);
  }

  return {
    id: row.id,
    name: row.name,
    description: row.description,
    artist: row.artist,
    image_url: row.url,
    source_url: row.source,
    rarity: row.rarity as Hamster['rarity'],
    likes: row.likes,
    // Always empty, and deliberately not a join: tags are out of scope
    // (issues #6/#7/#8 closed) and both tables are empty, so joining them
    // would cost a query per request to produce `[]`. The field stays in the
    // contract so the decision is reversible — put the join here.
    tags: [],
  };
}

/**
 * The cards behind a list of ids, keyed by id.
 *
 * Deduplicates: a booster can legitimately contain the same card twice, and
 * the caller re-expands the map in draw order.
 */
export async function loadHamstersByIds(
  exec: Executor,
  ids: readonly string[],
): Promise<Map<string, Hamster>> {
  const unique = [...new Set(ids)];
  if (unique.length === 0) return new Map();

  const rows = await exec
    .selectFrom('hamsters')
    .select(['id', 'name', 'description', 'artist', 'url', 'source', 'rarity', 'likes'])
    .where('id', 'in', unique)
    .execute();

  return new Map(rows.map((row) => [row.id, toHamster(row)]));
}
