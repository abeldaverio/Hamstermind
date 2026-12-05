-- Attribution coverage (issue 7.7, #58): every card must name its artist and
-- link back to the post it came from. The app displays `artist` from the API
-- rather than a string of its own, so a NULL here is a card shown with no
-- credit at all — which is the one thing #58 exists to prevent.
--
-- ⚠️  This file lives in database/checks/, NOT in database/scripts/, because
-- that folder is mounted into docker-entrypoint-initdb.d and everything in it
-- is executed on first startup.
--
--     docker compose exec -T db psql -U root -d hamstermind_db \
--       < database/checks/check-attribution.sql
--
-- Read-only: it inserts nothing and takes no lock worth the name.
--
-- 280 and not 288: 288 Instagram posts were collected, 8 were rejected by
-- hand, and the 280 that remain are the cards. The ticket's "288 cards" is
-- the post count, not the row count — the same discrepancy as in #47-#50.

WITH checks(label, expected, actual) AS (
    VALUES
    ('01 cards', '280',
     (SELECT count(*)::text FROM "hamsters")),

    ('02 artist filled on every card', '0 missing',
     (SELECT count(*) FILTER (WHERE artist IS NULL OR btrim(artist) = '') || ' missing'
        FROM "hamsters")),

    ('03 source filled on every card', '0 missing',
     (SELECT count(*) FILTER (WHERE source IS NULL OR btrim(source) = '') || ' missing'
        FROM "hamsters")),

    -- A source that is not an Instagram post URL would put a button on the
    -- card sheet that opens nothing; the app hides the action in that case,
    -- but a gap here is a dataset bug, not a UI one.
    ('04 every source is an instagram post', '0 odd',
     (SELECT count(*) FILTER (WHERE source NOT LIKE 'https://www.instagram.com/p/%') || ' odd'
        FROM "hamsters")),

    -- Informational: one artist today. More than one is not a failure, it is
    -- a signal that the credits screen's single name has to become a list.
    ('05 distinct artists', '1',
     (SELECT count(DISTINCT artist)::text FROM "hamsters"))
)
SELECT
    CASE WHEN expected = actual THEN 'PASS' ELSE 'FAIL' END AS result,
    label,
    expected,
    actual
FROM checks
ORDER BY label;
