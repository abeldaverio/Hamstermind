/**
 * Seeds the demo account played during the presentation (issue 8.1).
 *
 *   npm run seed:demo
 *
 * A grader who registers a fresh account sees an empty inventory, an empty
 * showcase and 0 %: none of the team's work. This writes an account that has
 * already been played — 80 % of the catalogue, visible duplicates, a composed
 * showcase — straight into the database.
 *
 * WHY IT WRITES SQL AND NOT 45 CALLS TO `POST /me/packs/open`: the endpoint is
 * rate-limited by design (one credit per PACK_INTERVAL_MS, capped at PACK_CREDIT_CAP), so
 * filling a collection through it would take hours and would depend on the
 * booster timer. The draw rules are not what this script demonstrates.
 *
 * IDEMPOTENT, AND DETERMINISTIC, WHICH ARE TWO DIFFERENT PROMISES:
 *
 *  - idempotent: the account is looked up by email and reused, and its
 *    collection / showcase / pack history are purged before being rewritten.
 *    `collection` is keyed on (user_id, hamster_id) and `showcase_slot` on
 *    (user_id, position), so an INSERT without that purge fails on the second
 *    run. Purge and rewrite happen in one transaction: a half-seeded demo
 *    account is worse than no demo account.
 *  - deterministic: which cards are owned, how many of each, and what sits in
 *    the showcase all come from a fixed seed, never from `ORDER BY random()`.
 *    The screenshots of issue 8.3 have to still match the screen on the day.
 *
 * The one field that deliberately moves between runs is `last_accrual_at`: it
 * is set to now, so the countdown starts when the seed runs and the grader sees
 * a live timer rather than a stale one.
 *
 * The 280 cards must already be loaded by `01_fill.sql` — this script does not
 * replace the seed CSV, it only gives one account a history.
 */
import { randomUUID } from 'node:crypto';
import { fileURLToPath } from 'node:url';
import { resolve } from 'node:path';
import { db } from '../src/db.js';
import type { Rarity } from '../src/db-types.js';
import { hashPassword, verifyPassword } from '../src/auth/password.js';
import { normaliseEmail, normalisePseudo } from '../src/schemas/identity.js';
import { getCompletion, percent1 } from '../src/catalogue/completion.js';
import type { Completion } from '../src/schemas/user.js';
import { computeShowcaseScore, SHOWCASE_SCORE_MAX, SHOWCASE_SLOTS } from '../src/showcase/score.js';

/** Normalised here, as every write of an identity must be. */
export const DEMO_EMAIL = normaliseEmail('demo@hamstermind.local');
export const DEMO_PSEUDO = normalisePseudo('demo');

/**
 * Hashed with argon2id like any other account, never stored in plaintext — a
 * demo account is still a row in the same `user` table, and the one thing worse
 * than a weak password here would be teaching the schema that plaintext is
 * acceptable. It is published in the README on purpose: local database, school
 * project, no real secret.
 */
export const DEMO_PASSWORD = 'hamstermind-demo';

export const DEMO_TITLE = 'Pick of the litter';

/** Enough to open a booster the moment the demo starts, without being at the cap. */
export const DEMO_PACK_CREDIT = 3;

/** Any fixed number. Changing it reshuffles the whole demo account. */
const SEED = 20_261_205;

/**
 * How many distinct cards the demo account owns per rarity.
 *
 * The real catalogue is 280 cards — 145 common, 86 rare, 39 ultra-rare, 10
 * legendary. (Issue 8.1 says 288 and "legendary 8/14"; those are the figures
 * from before the 8 rejected posts and before one-card-per-post, and they are
 * stale everywhere they appear. 288 is the number of Instagram posts.)
 *
 * 120 + 70 + 28 + 6 = 224 of 280 = exactly 80.0 %.
 *
 * The gaps widen with rarity on purpose: a demo account at 100 % legendary has
 * nothing left to show on the completion screen, and the per-rarity bars all
 * look the same. Legendary at 6/10 keeps the progression visible.
 */
const OWNED: Readonly<Record<Rarity, number>> = {
  common: 120,
  rare: 70,
  'ultra-rare': 28,
  legendary: 6,
};

/**
 * The nine showcase slots, in order of position.
 *
 * 4 legendary + 4 ultra-rare + 1 rare scores 4x30 + 4x10 + 1x3 = 163 of 270:
 * high enough to look earned, short of the maximum so the feature still has a
 * ceiling to reach. Nine distinct cards, because `showcase_slot_unique_card`
 * forbids the same card twice.
 */
const SHOWCASE_PLAN: ReadonlyArray<Rarity> = [
  'legendary',
  'legendary',
  'legendary',
  'legendary',
  'ultra-rare',
  'ultra-rare',
  'ultra-rare',
  'ultra-rare',
  'rare',
];

/**
 * How many copies of a card the player holds, drawn from this ladder.
 *
 * Mostly singles with a long tail, so the inventory shows a believable mix of
 * `x1` and a few loud `x7` / `x9` badges. Two of the fourteen entries are >= 5,
 * so over 224 cards roughly thirty land there; the assertions at the end of the
 * run check that rather than trusting the arithmetic.
 */
const AMOUNT_LADDER: ReadonlyArray<number> = [1, 1, 1, 1, 1, 1, 2, 2, 2, 3, 3, 4, 7, 9];

/**
 * Fixed point in the past for `first_obtained_at`, one card every 7 minutes.
 *
 * Explicit instead of letting the column default to `now()`: with the default,
 * a second run rewrites all 224 timestamps, `sort=obtained` returns a different
 * order, and "the same state" would only be true of the row counts. A fixed
 * date makes the whole table byte-identical across runs.
 */
const FIRST_OBTAINED_FROM = Date.UTC(2026, 10, 1, 9, 0, 0);
const FIRST_OBTAINED_STEP_MS = 7 * 60 * 1000;

/**
 * mulberry32, the same generator the pack-opening tests seed.
 *
 * Copied rather than imported: `src/` deliberately contains no PRNG — the
 * booster draw takes its randomness as a parameter (`src/packs/draw.ts`) — and
 * a script must not import from `tests/`. Eight lines of well-known arithmetic
 * is the cheaper duplication.
 */
function mulberry32(seed: number): () => number {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

/** Fisher-Yates, in place, on a copy. Deterministic for a given rng. */
function shuffled<T>(items: readonly T[], rng: () => number): T[] {
  const out = [...items];
  for (let i = out.length - 1; i > 0; i--) {
    const j = Math.floor(rng() * (i + 1));
    const a = out[i];
    const b = out[j];
    // Only to satisfy noUncheckedIndexedAccess: both indices are in range.
    if (a === undefined || b === undefined) continue;
    out[i] = b;
    out[j] = a;
  }
  return out;
}

const RARITIES: ReadonlyArray<Rarity> = ['common', 'rare', 'ultra-rare', 'legendary'];

type Owned = { hamster_id: string; amount: number; rarity: Rarity };

/** What the run produced, so a caller can assert on it without re-querying. */
export type DemoSummary = {
  user_id: string;
  distinct_cards: number;
  copies: number;
  completion: Completion;
  duplicates: number;
  highest_amount: number;
  showcase: ReadonlyArray<{ position: number; hamster_id: string; rarity: Rarity }>;
  showcase_score: number;
};

/**
 * Exported so `tests/seed-demo.test.ts` can run it twice in-process and compare
 * the two results. Spawning `npm run seed:demo` from a test would work but
 * would not let the test see this summary, only the printed text.
 *
 * It does NOT close the pool: the caller decides. The CLI runner below does.
 */
export async function seedDemo(): Promise<DemoSummary> {
  const rng = mulberry32(SEED);

  // One query per rarity, ordered by id so the input to the shuffle does not
  // depend on Postgres's physical row order.
  const pools = new Map<Rarity, string[]>();
  for (const rarity of RARITIES) {
    const rows = await db
      .selectFrom('hamsters')
      .select('id')
      .where('rarity', '=', rarity)
      .orderBy('id')
      .execute();
    pools.set(rarity, rows.map((r) => r.id));
  }

  const missing = RARITIES.filter((r) => (pools.get(r) ?? []).length < OWNED[r]);
  if (missing.length > 0) {
    const detail = missing
      .map((r) => `${r}: want ${OWNED[r]}, catalogue has ${(pools.get(r) ?? []).length}`)
      .join('; ');
    throw new Error(
      `the catalogue is too small for the demo plan (${detail}). ` +
        'Load the cards first: ./scripts/db-reset.sh, which runs 01_fill.sql.',
    );
  }

  // Draw the owned cards, then the amounts, rarity by rarity in a fixed order,
  // so every call to rng() happens in the same sequence on every run.
  const owned: Owned[] = [];
  const ownedByRarity = new Map<Rarity, string[]>();
  for (const rarity of RARITIES) {
    const picked = shuffled(pools.get(rarity) ?? [], rng).slice(0, OWNED[rarity]);
    ownedByRarity.set(rarity, picked);
    for (const hamster_id of picked) {
      const amount = AMOUNT_LADDER[Math.floor(rng() * AMOUNT_LADDER.length)] ?? 1;
      owned.push({ hamster_id, amount, rarity });
    }
  }

  // The showcase takes its cards from the owned ones, in plan order, so a
  // position always holds the rarity it was planned for.
  const taken = new Map<Rarity, number>();
  const slots = SHOWCASE_PLAN.map((rarity, index) => {
    const offset = taken.get(rarity) ?? 0;
    taken.set(rarity, offset + 1);
    const hamster_id = (ownedByRarity.get(rarity) ?? [])[offset];
    if (hamster_id === undefined) {
      throw new Error(`the demo owns too few ${rarity} cards to fill the showcase`);
    }
    return { position: index + 1, hamster_id, rarity };
  });

  const userId = await db.transaction().execute(async (trx) => {
    const existing = await trx
      .selectFrom('user')
      .select(['id', 'password_hash'])
      .where('email', '=', DEMO_EMAIL)
      .executeTakeFirst();

    // Re-hashing on every run would change password_hash each time for no
    // reason (argon2 salts), so the stored hash is kept when it still verifies.
    let password_hash: string;
    if (existing !== undefined && (await verifyPassword(existing.password_hash, DEMO_PASSWORD))) {
      password_hash = existing.password_hash;
    } else {
      password_hash = await hashPassword(DEMO_PASSWORD);
    }

    let id: string;
    if (existing === undefined) {
      id = randomUUID();
      await trx
        .insertInto('user')
        .values({
          id,
          pseudo: DEMO_PSEUDO,
          email: DEMO_EMAIL,
          password_hash,
          showcase_title: DEMO_TITLE,
          pack_credit: DEMO_PACK_CREDIT,
          last_accrual_at: new Date(),
        })
        .execute();
    } else {
      id = existing.id;
      await trx
        .updateTable('user')
        .set({
          pseudo: DEMO_PSEUDO,
          password_hash,
          showcase_title: DEMO_TITLE,
          pack_credit: DEMO_PACK_CREDIT,
          last_accrual_at: new Date(),
        })
        .where('id', '=', id)
        .execute();
    }

    // Purge before insert, and in this order: showcase_slot and collection are
    // independent of each other, but pack_opening_card hangs off pack_opening
    // by ON DELETE CASCADE, so deleting the openings takes its cards with it.
    await trx.deleteFrom('showcase_slot').where('user_id', '=', id).execute();
    await trx.deleteFrom('collection').where('user_id', '=', id).execute();
    await trx.deleteFrom('pack_opening').where('user_id', '=', id).execute();

    await trx
      .insertInto('collection')
      .values(
        owned.map((card, index) => ({
          user_id: id,
          hamster_id: card.hamster_id,
          amount: card.amount,
          first_obtained_at: new Date(FIRST_OBTAINED_FROM + index * FIRST_OBTAINED_STEP_MS),
        })),
      )
      .execute();

    await trx
      .insertInto('showcase_slot')
      .values(slots.map((s) => ({ user_id: id, position: s.position, hamster_id: s.hamster_id })))
      .execute();

    return id;
  });

  // Read the result back through the API's own code, not through a second
  // formula of its own: if getCompletion and this script disagreed, the number
  // printed here would not be the number the app shows.
  const completion = await getCompletion(db, userId);
  const score = computeShowcaseScore(slots.map((s) => s.rarity));
  const duplicates = owned.filter((c) => c.amount >= 5);

  const problems: string[] = [];
  if (completion.percent < 78 || completion.percent > 82) {
    problems.push(`completion is ${completion.percent} %, outside the 78-82 % the demo wants`);
  }
  if (completion.by_rarity.legendary.owned >= completion.by_rarity.legendary.total) {
    problems.push('every legendary is owned, so the completion screen has nothing left to show');
  }
  if (slots.length !== SHOWCASE_SLOTS) {
    problems.push(`${slots.length} showcase slots instead of ${SHOWCASE_SLOTS}`);
  }
  if (slots.filter((s) => s.rarity === 'legendary').length < 3) {
    problems.push('fewer than 3 legendary cards in the showcase');
  }
  if (slots.filter((s) => s.rarity === 'ultra-rare').length < 3) {
    problems.push('fewer than 3 ultra-rare cards in the showcase');
  }
  if (duplicates.length === 0) {
    problems.push('no card with 5 copies or more, so the duplicate badge never appears');
  }
  if (problems.length > 0) {
    throw new Error(
      `the demo account was written but does not meet what the demo needs:\n  - ${problems.join('\n  - ')}`,
    );
  }

  return {
    user_id: userId,
    distinct_cards: owned.length,
    copies: owned.reduce((n, c) => n + c.amount, 0),
    completion,
    duplicates: duplicates.length,
    highest_amount: Math.max(...duplicates.map((c) => c.amount)),
    showcase: slots,
    showcase_score: score,
  };
}

/** The human-readable report, printed by the CLI only. */
export function formatSummary(s: DemoSummary): string {
  return [
    `demo account seeded: ${DEMO_PSEUDO} / ${DEMO_EMAIL} / password "${DEMO_PASSWORD}"`,
    `  collection     ${s.distinct_cards} distinct cards, ${s.copies} copies in all`,
    `  completion     ${s.completion.percent} % (${s.completion.owned} of ${s.completion.total})`,
    ...RARITIES.slice()
      .reverse()
      .map((r) => {
        const t = s.completion.by_rarity[r];
        // percent1 is the API's own rounding; a second formula here could
        // print a figure the completion screen never shows.
        return `    ${r.padEnd(11)}${String(t.owned).padStart(3)} / ${String(t.total).padEnd(4)} ${percent1(t.owned, t.total)} %`;
      }),
    `  duplicates     ${s.duplicates} cards at 5 copies or more (highest: x${s.highest_amount})`,
    `  showcase       "${DEMO_TITLE}", ${s.showcase.length} slots, score ${s.showcase_score} of ${SHOWCASE_SCORE_MAX}`,
    `  pack credit    ${DEMO_PACK_CREDIT}, timer restarted now`,
  ].join('\n');
}

/**
 * Run only when invoked as a script. Without this guard, importing anything
 * from this file — which the test does — would reseed the database as a side
 * effect of the import, before the first assertion ran.
 */
if (process.argv[1] !== undefined && fileURLToPath(import.meta.url) === resolve(process.argv[1])) {
  try {
    console.log(formatSummary(await seedDemo()));
  } finally {
    // Without this the pg pool keeps the event loop alive and the script hangs
    // after printing its summary.
    await db.destroy();
  }
}
