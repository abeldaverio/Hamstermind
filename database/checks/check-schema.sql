-- Structural verification of schema v2 (issue 2.3).
--
-- ⚠️  This file lives in database/checks/, NOT in database/scripts/, because
-- that folder is mounted into docker-entrypoint-initdb.d and everything in it
-- is executed on first startup.
--
--     docker compose exec -T db psql -U root -d hamstermind_db \
--       -f /checks/check-schema.sql
--
-- or, without the mount:
--     docker compose exec -T db psql -U root -d hamstermind_db \
--       < database/checks/check-schema.sql

WITH checks(label, expected, actual) AS (
    VALUES
    ('01 base tables = 8', '8',
     (SELECT count(*)::text FROM information_schema.tables
      WHERE table_schema = 'public' AND table_type = 'BASE TABLE')),

    ('02 user.password_hash exists', 'true',
     (SELECT EXISTS (SELECT 1 FROM information_schema.columns
      WHERE table_name = 'user' AND column_name = 'password_hash')::text)),

    ('03 user.password is gone', 'false',
     (SELECT EXISTS (SELECT 1 FROM information_schema.columns
      WHERE table_name = 'user' AND column_name = 'password')::text)),

    ('04 idx_hamsters_rarity', '1',
     (SELECT count(*)::text FROM pg_indexes
      WHERE indexname = 'idx_hamsters_rarity')),

    ('05 collection cascading FKs = 2', '2',
     (SELECT count(*)::text FROM pg_constraint
      WHERE conrelid = 'collection'::regclass AND contype = 'f'
        AND confdeltype = 'c')),

    ('06 user_pseudo_unique', '1',
     (SELECT count(*)::text FROM pg_constraint
      WHERE conname = 'user_pseudo_unique')),

    ('07 showcase position CHECK', '1',
     (SELECT count(*)::text FROM pg_constraint
      WHERE conrelid = 'showcase_slot'::regclass AND contype = 'c')),

    ('08 showcase unique card', '1',
     (SELECT count(*)::text FROM pg_constraint
      WHERE conname = 'showcase_slot_unique_card')),

    ('09 pack_opening_card has no PK', '0',
     (SELECT count(*)::text FROM pg_constraint
      WHERE conrelid = 'pack_opening_card'::regclass AND contype = 'p')),

    ('10 hamsters.likes is nullable', 'YES',
     (SELECT is_nullable FROM information_schema.columns
      WHERE table_name = 'hamsters' AND column_name = 'likes')),

    ('11 user.pack_credit default', '1',
     (SELECT column_default FROM information_schema.columns
      WHERE table_name = 'user' AND column_name = 'pack_credit')),

    ('12 seed loaded (cards > 0)', 'true',
     (SELECT (count(*) > 0)::text FROM "hamsters"))
)
SELECT label,
       expected,
       coalesce(actual, '<null>') AS actual,
       CASE WHEN actual = expected THEN 'PASS' ELSE '*** FAIL ***' END AS status
FROM checks
ORDER BY label;
