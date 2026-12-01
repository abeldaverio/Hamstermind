-- Behavioural verification of schema v2 (issue 2.3): the constraints are
-- exercised for real, then everything is rolled back. Safe to run against a
-- database holding data.
--
--     docker compose exec -T db psql -U root -d hamstermind_db \
--       < database/checks/check-constraints.sql

BEGIN;

DO $$
DECLARE
    u1   UUID := gen_random_uuid();
    u2   UUID := gen_random_uuid();
    pack UUID := gen_random_uuid();
    h1   UUID;
    h2   UUID;
    n    INTEGER;
    ok   BOOLEAN;
BEGIN
    SELECT id INTO h1 FROM "hamsters" ORDER BY id LIMIT 1;
    SELECT id INTO h2 FROM "hamsters" ORDER BY id DESC LIMIT 1;
    IF h1 IS NULL OR h1 = h2 THEN
        RAISE EXCEPTION 'needs at least 2 cards in "hamsters" to run';
    END IF;

    -- defaults ------------------------------------------------------------
    INSERT INTO "user" ("id", "email", "pseudo", "password_hash")
    VALUES (u1, 'check1@test.local', 'check_user_1', '$argon2-fake');

    SELECT pack_credit INTO n FROM "user" WHERE id = u1;
    IF n <> 1 THEN RAISE EXCEPTION 'FAIL: pack_credit default = %, expected 1', n; END IF;
    RAISE NOTICE 'PASS  pack_credit defaults to 1';

    SELECT last_accrual_at IS NOT NULL AND created_at IS NOT NULL INTO ok
    FROM "user" WHERE id = u1;
    IF NOT ok THEN RAISE EXCEPTION 'FAIL: last_accrual_at / created_at not filled'; END IF;
    RAISE NOTICE 'PASS  last_accrual_at and created_at are filled';

    -- unique pseudo -------------------------------------------------------
    BEGIN
        INSERT INTO "user" ("id", "email", "pseudo", "password_hash")
        VALUES (u2, 'check2@test.local', 'check_user_1', '$argon2-fake');
        RAISE EXCEPTION 'FAIL: a duplicate pseudo was accepted';
    EXCEPTION WHEN unique_violation THEN
        RAISE NOTICE 'PASS  duplicate pseudo rejected by user_pseudo_unique';
    END;

    -- showcase position CHECK ---------------------------------------------
    BEGIN
        INSERT INTO "showcase_slot" ("user_id", "position", "hamster_id")
        VALUES (u1, 10, h1);
        RAISE EXCEPTION 'FAIL: position 10 was accepted';
    EXCEPTION WHEN check_violation THEN
        RAISE NOTICE 'PASS  position 10 rejected by the CHECK';
    END;
    BEGIN
        INSERT INTO "showcase_slot" ("user_id", "position", "hamster_id")
        VALUES (u1, 0, h1);
        RAISE EXCEPTION 'FAIL: position 0 was accepted';
    EXCEPTION WHEN check_violation THEN
        RAISE NOTICE 'PASS  position 0 rejected by the CHECK';
    END;

    -- same card twice in one showcase -------------------------------------
    INSERT INTO "showcase_slot" ("user_id", "position", "hamster_id") VALUES (u1, 1, h1);
    BEGIN
        INSERT INTO "showcase_slot" ("user_id", "position", "hamster_id") VALUES (u1, 2, h1);
        RAISE EXCEPTION 'FAIL: the same card was accepted in two positions';
    EXCEPTION WHEN unique_violation THEN
        RAISE NOTICE 'PASS  same card in two positions rejected';
    END;

    -- a booster may draw the same card twice ------------------------------
    INSERT INTO "pack_opening" ("id", "user_id") VALUES (pack, u1);
    INSERT INTO "pack_opening_card" ("pack_opening_id", "hamster_id", "was_new")
    VALUES (pack, h1, true), (pack, h1, false);
    RAISE NOTICE 'PASS  pack_opening_card accepts the same card twice';

    -- the cascade: THE test that validates the foreign key work -----------
    INSERT INTO "collection" ("user_id", "hamster_id", "amount") VALUES (u1, h1, 2), (u1, h2, 1);

    DELETE FROM "user" WHERE id = u1;

    SELECT count(*) INTO n FROM "collection" WHERE user_id = u1;
    IF n <> 0 THEN RAISE EXCEPTION 'FAIL: % collection rows survived', n; END IF;
    SELECT count(*) INTO n FROM "showcase_slot" WHERE user_id = u1;
    IF n <> 0 THEN RAISE EXCEPTION 'FAIL: % showcase_slot rows survived', n; END IF;
    SELECT count(*) INTO n FROM "pack_opening" WHERE user_id = u1;
    IF n <> 0 THEN RAISE EXCEPTION 'FAIL: % pack_opening rows survived', n; END IF;
    SELECT count(*) INTO n FROM "pack_opening_card" WHERE pack_opening_id = pack;
    IF n <> 0 THEN RAISE EXCEPTION 'FAIL: % pack_opening_card rows survived', n; END IF;
    RAISE NOTICE 'PASS  deleting the account cascaded collection, showcase_slot, pack_opening and pack_opening_card';

    RAISE NOTICE '--- all behavioural checks passed ---';
END $$;

ROLLBACK;
