import { type Expression, type SqlBool, sql } from 'kysely';
import type { Rarity } from '../db-types.js';
import type { Executor } from '../packs/cards.js';
import type { Hamster } from '../schemas/hamster.js';

/**
 * Reading the catalogue (6.1). Everything that turns `hamsters` rows into the
 * `Hamster` of the frozen contract lives here, because four endpoints need it:
 * `GET /hamsters`, `GET /hamsters/{id}` (6.2), `GET /me/collection` (6.3) and
 * `POST /me/packs/open` (5.3).
 *
 * Two columns are RENAMED on the way out — `url` -> `image_url`, `source` ->
 * `source_url`. Doing that mapping in one endpoint only is the kind of bug B
 * finds at 2 a.m.
 */

/**
 * The tags of one card, aggregated in the SAME query rather than one query per
 * card. A correlated subquery rather than a join: a join would return a card
 * once per tag, which silently multiplies rows and breaks `total`.
 *
 * It returns `[]` for every card today — tags are out of scope (issues #6/#7/#8
 * closed) and both tables are empty — but the aggregation is real, so the
 * decision stays reversible and `tags` never has to be special-cased again.
 */
export const TAGS = sql<string[]>`coalesce(
  (select array_agg(t."label" order by t."label")
     from "hamster_tag" ht
     join "tag" t on t."id" = ht."tag_id"
    where ht."hamster_id" = "hamsters"."id"),
  '{}'
)`;

export const COLUMNS = ['id', 'name', 'description', 'artist', 'url', 'source', 'rarity', 'likes'] as const;

type HamsterRow = {
  id: string;
  name: string;
  description: string;
  artist: string;
  url: string;
  source: string;
  rarity: Rarity | null;
  likes: number | null;
  tags: string[] | null;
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
    rarity: row.rarity,
    // NULL-able in the schema and NULL on all 280 rows until EPIC-1 runs with
    // an Instagram login (issue #4). Declaring it non-nullable in the contract
    // would 500 the endpoint on the starting data.
    likes: row.likes,
    tags: row.tags ?? [],
  };
}

export type HamsterFilters = {
  rarity?: Rarity;
  /** A tag label. Always matches nothing today — see `TAGS` above. */
  tag?: string;
};

/**
 * The filters, as SQL fragments rather than a chain on a typed query builder.
 *
 * The reason is reuse: `GET /hamsters` filters over `hamsters` alone while
 * `GET /me/collection` (6.3) filters over a `collection` join, and Kysely
 * cannot type one builder helper across both FROM clauses. Fragments that name
 * the table explicitly work on any query that includes `hamsters`, which keeps
 * ONE definition of these two clauses — `total` computed with different filters
 * than the items is what makes an infinite scroll ask for pages that do not
 * exist.
 */
export function hamsterFilterClauses(filters: HamsterFilters): Expression<SqlBool>[] {
  const clauses: Expression<SqlBool>[] = [];

  if (filters.rarity !== undefined) {
    clauses.push(sql<SqlBool>`"hamsters"."rarity" = ${filters.rarity}`);
  }

  if (filters.tag !== undefined) {
    // EXISTS, not a join: a card carrying two matching tags would come back
    // twice through a join, and `total` would count it twice.
    clauses.push(sql<SqlBool>`exists (
      select 1
        from "hamster_tag" ht
        join "tag" t on t."id" = ht."tag_id"
       where ht."hamster_id" = "hamsters"."id"
         and t."label" = ${filters.tag}
    )`);
  }

  return clauses;
}

export type HamsterPage = {
  items: Hamster[];
  total: number;
};

/**
 * One page of the catalogue, plus the count under the SAME filters.
 *
 * `ORDER BY name, id`: without an explicit order PostgreSQL promises nothing
 * between two queries, and cards appear twice or vanish between `page=1` and
 * `page=2`. `id` breaks ties between namesakes — the generated card names are
 * not unique, so ordering on `name` alone is not stable.
 */
export async function listHamsters(
  exec: Executor,
  filters: HamsterFilters,
  page: number,
  pageSize: number,
): Promise<HamsterPage> {
  const clauses = hamsterFilterClauses(filters);

  const rows = await exec
    .selectFrom('hamsters')
    .select([...COLUMNS, TAGS.as('tags')])
    .where((eb) => eb.and(clauses))
    .orderBy('name')
    .orderBy('id')
    .limit(pageSize)
    .offset((page - 1) * pageSize)
    .execute();

  const counted = await exec
    .selectFrom('hamsters')
    .select((eb) => eb.fn.countAll<string>().as('total'))
    .where((eb) => eb.and(clauses))
    .executeTakeFirstOrThrow();

  return { items: rows.map(toHamster), total: Number(counted.total) };
}

/**
 * The cards behind a list of ids, keyed by id.
 *
 * Deduplicates: a booster can legitimately contain the same card twice, and the
 * caller re-expands the map in draw order.
 */
export async function loadHamstersByIds(
  exec: Executor,
  ids: readonly string[],
): Promise<Map<string, Hamster>> {
  const unique = [...new Set(ids)];
  if (unique.length === 0) return new Map();

  const rows = await exec
    .selectFrom('hamsters')
    .select([...COLUMNS, TAGS.as('tags')])
    .where('id', 'in', unique)
    .execute();

  return new Map(rows.map((row) => [row.id, toHamster(row)]));
}

/**
 * One card by id, or `undefined`.
 *
 * Same columns, same mapper, same tag aggregation as the list: the detail page
 * showing a different image from the grid is exactly the discrepancy nobody
 * notices until the defence.
 */
export async function findHamsterById(exec: Executor, id: string): Promise<Hamster | undefined> {
  const row = await exec
    .selectFrom('hamsters')
    .select([...COLUMNS, TAGS.as('tags')])
    .where('id', '=', id)
    .executeTakeFirst();

  return row === undefined ? undefined : toHamster(row);
}
