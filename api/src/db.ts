import { Kysely, PostgresDialect } from 'kysely';
import { Pool } from 'pg';
import type { DB } from './db-types.js';
import { env } from './env.js';

/**
 * The shared pg pool.
 *
 * `max` must stay >= 2. The concurrency test for pack opening needs two
 * simultaneous transactions to prove the row lock works; with a pool of 1 they
 * are serialised by the pool itself, the test passes even without the lock, and
 * the double-opening bug ships.
 */
export const pool = new Pool({
  connectionString: env.DATABASE_URL,
  max: 10,
});

/** The single Kysely instance, typed by the generated schema. */
export const db = new Kysely<DB>({
  dialect: new PostgresDialect({ pool }),
});
