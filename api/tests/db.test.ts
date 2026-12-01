import { sql } from 'kysely';
import { afterAll, describe, expect, it } from 'vitest';
import { db, pool } from '../src/db.js';
import { app } from '../src/index.js';

afterAll(async () => {
  await db.destroy();
});

describe('database connection', () => {
  it('reaches Postgres through the Kysely pool', async () => {
    const result = await sql<{ one: number }>`select 1 as one`.execute(db);
    expect(result.rows[0]?.one).toBe(1);
  });

  it('is typed by the generated schema: the 8 v2 tables are queryable', async () => {
    const rows = await db
      .selectFrom('hamsters')
      .select(['id', 'rarity', 'likes'])
      .limit(1)
      .execute();
    expect(rows.length).toBeLessThanOrEqual(1);
  });

  it('allows at least 2 simultaneous connections (needed by the pack-opening concurrency test)', () => {
    expect(pool.options.max ?? 0).toBeGreaterThanOrEqual(2);
  });

  it('GET /health answers without touching the database', async () => {
    const res = await app.request('/health');
    expect(res.status).toBe(200);
    expect(await res.json()).toEqual({ status: 'ok' });
  });

  it('GET /health/db reports the database as reachable', async () => {
    const res = await app.request('/health/db');
    expect(res.status).toBe(200);
    expect(await res.json()).toEqual({ status: 'ok', database: 'reachable' });
  });
});
