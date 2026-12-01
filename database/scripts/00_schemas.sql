-- Hamstermind — schema v2
--
-- ⚠️  This file runs ONLY ONCE, when the postgres image initialises an empty
-- data directory. Once the hamstermind_pgdata volume exists, editing it changes
-- nothing until `docker compose down -v`. It is also NOT idempotent
-- (CREATE TYPE rarity fails if the type exists), so never run it by hand
-- against a live database.
--
-- DECISION (issue 2.3) — rewritten in place, no numbered migrations.
-- The scripts in docker-entrypoint-initdb.d only ever run on a virgin volume,
-- so a migration chain buys nothing while the database holds no data worth
-- keeping. It would also be actively dangerous here: the folder executes in
-- ALPHABETICAL order, so a `02_schema_v2.sql` would run AFTER `01_fill.sql`
-- and the COPY would hit the old table. Changing the schema means editing this
-- file and running `docker compose down -v && docker compose up -d`.
--
-- DECISION (issue 2.3) — a card cannot appear twice in the same showcase.
-- See the constraint on "showcase_slot" at the bottom of this file.


CREATE TABLE "user" (
    "id"              UUID         PRIMARY KEY,
    "email"           VARCHAR(255) NOT NULL,
    "pseudo"          VARCHAR(255) NOT NULL,
    -- argon2 digest, never a plaintext password. v1 called this column
    -- "password", which invited storing exactly the wrong thing.
    "password_hash"   VARCHAR(255) NOT NULL,
    -- Booster credits in stock. A new account starts with one, so the very
    -- first thing a player can do is open a pack.
    "pack_credit"     INTEGER      NOT NULL DEFAULT 1,
    -- Anchor for the lazy accrual: credits are computed per request from this
    -- timestamp, so there is no cron job anywhere in the project.
    "last_accrual_at" TIMESTAMPTZ  NOT NULL DEFAULT now(),
    "created_at"      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    -- Free-text title shown above the showcase. Nullable: the API returns null,
    -- never an empty string.
    "showcase_title"  VARCHAR(128),
    CONSTRAINT "user_email_unique"  UNIQUE ("email"),
    CONSTRAINT "user_pseudo_unique" UNIQUE ("pseudo")
);


CREATE TYPE rarity AS ENUM ('legendary', 'ultra-rare', 'rare', 'common');

CREATE TABLE "hamsters" (
    "id"          UUID         PRIMARY KEY,
    "name"        VARCHAR(255) NOT NULL,
    "description" TEXT         NOT NULL,
    "artist"      VARCHAR(255) NOT NULL,
    -- Permanent image link, derived from the post shortcode by
    -- scraping/build_dataset.py:
    --     https://www.instagram.com/p/<shortcode>/media/?size=l
    -- Unsigned and with no expiry: Instagram resolves it to the current CDN
    -- image on each request, so it never goes stale and never needs refreshing.
    -- It replaces the signed CDN URL this column used to hold, which died after
    -- ~4 days. The images are still never stored.
    --
    -- Up to 640x640 but usually 320x320 (~12 KB): size=l falls back to 320 for
    -- posts with no 640 version.
    --
    -- NOTE the CDN sets cross-origin-resource-policy: same-origin, so a BROWSER
    -- refuses to render these cross-origin (true of the old signed URLs too).
    -- Android/Coil is unaffected; any web client must proxy them through its own
    -- origin, as scrapping/image_proxy.py does for the Streamlit tools.
    "url"         TEXT         NOT NULL,
    "source"      TEXT         NOT NULL,
    "rarity"      rarity,
    -- Instagram like count the rarity is derived from. MUST stay nullable:
    -- EPIC-1 fills it in parallel, and NOT NULL here would make the COPY in
    -- 01_fill.sql fail on every row.
    "likes"       INTEGER
);

-- Every booster draw filters by rarity, so this index is on the hot path.
CREATE INDEX "idx_hamsters_rarity" ON "hamsters" ("rarity");


CREATE TABLE "collection" (
    "user_id"           UUID        NOT NULL,
    "hamster_id"        UUID        NOT NULL,
    "amount"            INTEGER     NOT NULL,
    "first_obtained_at" TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY ("user_id", "hamster_id"),
    -- BOTH foreign keys cascade. Without the first one, deleting an account is
    -- impossible; without the second, removing a card is.
    CONSTRAINT "collection_user_id_foreign"
        FOREIGN KEY ("user_id") REFERENCES "user" ("id") ON DELETE CASCADE,
    CONSTRAINT "collection_hamster_id_foreign"
        FOREIGN KEY ("hamster_id") REFERENCES "hamsters" ("id") ON DELETE CASCADE
);


CREATE TABLE "tag" (
    "id"    SERIAL      PRIMARY KEY,
    "label" VARCHAR(64) NOT NULL UNIQUE
);

CREATE TABLE "hamster_tag" (
    "hamster_id" UUID    NOT NULL REFERENCES "hamsters" ("id") ON DELETE CASCADE,
    "tag_id"     INTEGER NOT NULL REFERENCES "tag" ("id")      ON DELETE CASCADE,
    PRIMARY KEY ("hamster_id", "tag_id")
);


CREATE TABLE "pack_opening" (
    "id"        UUID        PRIMARY KEY,
    "user_id"   UUID        NOT NULL REFERENCES "user" ("id") ON DELETE CASCADE,
    "opened_at" TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE "pack_opening_card" (
    "pack_opening_id" UUID    NOT NULL REFERENCES "pack_opening" ("id") ON DELETE CASCADE,
    "hamster_id"      UUID    NOT NULL REFERENCES "hamsters" ("id"),
    -- Whether this card was new to the player at draw time, for the "NEW" badge.
    "was_new"         BOOLEAN NOT NULL
    -- DELIBERATELY NO PRIMARY KEY. A booster can legitimately draw the same
    -- card twice, so (pack_opening_id, hamster_id) is not unique. Adding the
    -- "cleaner looking" primary key here makes pack opening fail at random.
);


CREATE TABLE "showcase_slot" (
    "user_id"    UUID     NOT NULL REFERENCES "user" ("id") ON DELETE CASCADE,
    "position"   SMALLINT NOT NULL CHECK ("position" BETWEEN 1 AND 9),
    "hamster_id" UUID     NOT NULL REFERENCES "hamsters" ("id"),
    PRIMARY KEY ("user_id", "position"),
    -- One showcase per player, so no "showcase" table: the pair
    -- (user_id, position) is enough.
    --
    -- DECISION (issue 2.3): the same card cannot occupy two positions. Without
    -- this, the optimal showcase under the score of issue 7.2 is nine copies of
    -- your best legendary, which empties the feature of its point. The API
    -- answers DUPLICATE_CARD.
    CONSTRAINT "showcase_slot_unique_card" UNIQUE ("user_id", "hamster_id")
);
