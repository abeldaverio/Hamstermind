/**
 * Compile-time assertions on the generated types. This file has no runtime
 * behaviour; its whole value is that `npm run typecheck` fails the day the
 * generated types stop being strict.
 *
 * Each `@ts-expect-error` below MUST remain an error. If the typing ever
 * weakens — `rarity` coming out as `string`, for instance — TypeScript
 * reports "Unused '@ts-expect-error' directive" and the build fails. That is
 * the point: a silent regression becomes a red build.
 *
 * Regenerate the types with `npm run db:types` after any schema change.
 */
import type { Insertable, Selectable } from 'kysely';
import type { DB, Hamsters, ShowcaseSlot, User } from './db-types.js';

// ── the 8 tables of schema v2 are all in the DB interface ──────────────────
const _tables: (keyof DB)[] = [
  'user',
  'hamsters',
  'collection',
  'tag',
  'hamster_tag',
  'pack_opening',
  'pack_opening_card',
  'showcase_slot',
];

// ── rarity is the 4-value union, not string ────────────────────────────────
const _rarityOk: Selectable<Hamsters>['rarity'] = 'ultra-rare';
// @ts-expect-error 'mythic' is not part of the rarity enum
const _rarityBad: Selectable<Hamsters>['rarity'] = 'mythic';

// ── likes is nullable (EPIC-1 fills it later) ──────────────────────────────
const _likesNull: Selectable<Hamsters>['likes'] = null;

// ── columns with a DEFAULT are optional on insert ──────────────────────────
const _insertUser: Insertable<User> = {
  id: '00000000-0000-0000-0000-000000000000',
  email: 'a@b.com',
  pseudo: 'gauthier',
  password_hash: '$argon2id$...',
  // no pack_credit, no last_accrual_at, no created_at: all Generated
};

// ── the v1 `password` column is gone for good ──────────────────────────────
// The directive sits on the property, not on the statement: an excess-property
// error is reported where the property is written.
const _insertUserV1: Insertable<User> = {
  id: '00000000-0000-0000-0000-000000000000',
  email: 'a@b.com',
  pseudo: 'gauthier',
  password_hash: '$argon2id$...',
  // @ts-expect-error `password` no longer exists; the column is `password_hash`
  password: 'plaintext',
};

// ── a showcase slot always carries its three columns ───────────────────────
// @ts-expect-error hamster_id is required
const _slotIncomplete: Insertable<ShowcaseSlot> = {
  user_id: '00000000-0000-0000-0000-000000000000',
  position: 1,
};

export type { _tables, _rarityOk, _rarityBad, _likesNull, _insertUser, _insertUserV1, _slotIncomplete };
