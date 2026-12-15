# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Hamstermind is a gacha card-collecting game. Cards are hamster memes by Instagram artist
`@almarts27`, and rarity is a 50/30/15/5 % split of the catalogue, ranked by each post's
like count once a login makes those counts reachable (see "`likes` is NULL" below). Android (Kotlin/Compose)
+ REST API (Hono/TypeScript/Kysely) + PostgreSQL. Course project for ADMD, Chung-Ang University.

## Commands

### Database

```bash
docker compose up -d db              # postgres only
docker compose up -d                 # postgres, then the api once it is healthy
./scripts/db-reset.sh                # rebuild from scratch, asks for confirmation
./scripts/db-reset.sh --yes          # same, unattended

docker compose exec db psql -U root -d hamstermind_db -c '\dt'
docker compose exec -T db psql -U root -d hamstermind_db < database/checks/check-schema.sql
```

`cp database/.env.example database/.env` is required once before the first start, or Compose
fails with a bare "env file not found" that names no variable.

### API

```bash
cd api && npm install
npm run dev          # tsx watch, reloads on save
MOCK=1 npm run dev   # serve fixtures, no Postgres needed  <- see "Two modes" below
npm test             # vitest
npm run typecheck    # tsc over src/ and tests/
npm run db:types     # regenerate src/db-types.ts FROM THE LIVE DATABASE
npx vitest run tests/auth-middleware.test.ts   # a single test file
```

`cp api/.env.example api/.env` once. The server refuses to start on an invalid environment and
names the offending variable; `JWT_SECRET` needs 32+ characters.

### Python tooling

```bash
python3 -m venv .venv && .venv/bin/pip install -r scraping/requirements.txt
.venv/bin/python scraping/build_dataset.py --dry-run     # preview, writes nothing
.venv/bin/python scraping/build_dataset.py               # apply; needs no network
cd scrapping && ../.venv/bin/streamlit run app.py --server.port 8501
```

### Android

Open **`android/`** in Android Studio, not the repository root — the root is a
multi-component repo with no Gradle build in it.

```bash
cd android
./gradlew assembleDebug                  # debug APK
./gradlew test                           # JVM unit tests, no device
./gradlew installDebug                   # push to a running emulator
./gradlew connectedDebugAndroidTest      # instrumented tests, needs a device
./gradlew lint                           # ~10 min on a cold cache
```

`echo "sdk.dir=$HOME/Android/Sdk" > android/local.properties` once, unless
Studio has already written it. The emulator needs **API 26+** (`minSdk 26`).
Full rationale for every build value is in `android/README.md`.

## The things that cost hours if you don't know them

**`docker-entrypoint-initdb.d` runs once, ever.** `database/scripts/` is mounted there, so
editing `00_schemas.sql`, `01_fill.sql` or a CSV in `database/data/` changes **nothing** while
the volume exists. Always go through `./scripts/db-reset.sh`, which does the `down -v` for you.
Never put a verification query in `database/scripts/` — that folder is executed on startup;
assertions belong in `database/checks/`.

**The seed CSV is the source of truth, not the database.** `database/data/hamsters.csv` is what
`01_fill.sql` loads, and the database is disposable. A card deleted or renamed through a
Streamlit app lives only in the database until the seed is re-exported, and the next reset
silently brings it back. The export is the 📤 button in `scrapping/app.py`, or:

```bash
docker compose exec -T db psql -U root -d hamstermind_db \
  -c "COPY (SELECT id,name,description,artist,url,source,rarity,likes FROM \"hamsters\" ORDER BY id)
      TO STDOUT WITH CSV HEADER" > database/data/hamsters.csv
```

Export through Postgres, never by string concatenation: the captions are multi-line and must
stay correctly quoted. After changing the row count, update `EXPECTED_CARDS` in
`scripts/db-reset.sh` (the export button does this for you).

**Each checkout is its own Compose project.** From a directory named `Hamstermind-leo` the
volume is `hamstermind-leo_pgdata`, not `hamstermind_pgdata`. So `down -v` here never touches a
sibling clone's data — and bringing this one up gives a *separate* database, seeded from this
checkout's CSV.

**The Android build has three traps, all with misleading errors.** AGP 9
compiles Kotlin itself, so applying `org.jetbrains.kotlin.android` is a hard
error — but the Compose *compiler* plugin is still required, and omitting it
fails configuration with a message about Kotlin 2.0. `compileSdkMinor = 1` is
load-bearing: Compose 1.13 refuses any consumer below API 37.1, and the error
only "recommends" raising compileSdk. And the `java { toolchain { … } }` block
is what stops Gradle compiling with whatever JVM launched it; without it, a
machine whose `java` is a JRE fails with "does not provide the required
capabilities: [JAVA_COMPILER]", which names no version.

**The app cannot reach `10.0.2.2` without asking.** From Android 16 (API 36),
connections to private addresses are behind the `ACCESS_LOCAL_NETWORK` runtime
permission. An app that never asks has them dropped with no exception worth
reading — OkHttp reports a plain connect failure, the screen says *"Server
unreachable at 10.0.2.2:3000"*, and `curl` from the same device works, which
sends everybody to look at the server. `MainActivity.requestLocalNetworkAccessIfNeeded`
asks on start, and only when the configured host is not loopback: `localhost`
over `adb reverse tcp:3000 tcp:3000` is exempt, so a build pointing there shows
no dialog. The cleartext exception in `app/src/main/res/xml/network_security_config.xml`
is a *different* rule — it lives in `main`, not in a debug overlay, because the
APK in `release/` runs the same demo.

**Schema changes have an order.** `src/db-types.ts` is generated from the **live database**, not
from the SQL files. SQL is the source of truth, the types are derived:

```
edit database/scripts/00_schemas.sql  ->  ./scripts/db-reset.sh  ->  npm run db:types
```

## Two modes, and why mock cannot run in Docker

The 12 endpoints were **declared in OpenAPI before being implemented** (issue 3.4; the real
handlers are EPIC-4 to EPIC-7, one ticket at a time). `src/handlers/index.ts` is the list of the
ones mounted for real, and **all 12 are now there** — EPIC-4 through EPIC-7 are implemented
against Postgres. Consequences when you run the API for real:

- an unknown path requested **without** a token answers `401`, not `404`, because
  `app.use('*', auth)` runs before routing resolves
- `npm test` needs `docker compose up -d db`: the handler tests insert real rows (they clean up
  after themselves, by prefix)

`MOCK=1` serves fixtures from `src/mock/` instead, which is how anyone sees the API work. It
**cannot run in the container**: `docker-compose.yaml` forces `NODE_ENV=production` and
`src/env.ts` has `.refine(e => !(e.NODE_ENV === 'production' && e.MOCK))`. Stop the `api`
service and use `MOCK=1 npm run dev` locally. "See it working" and "run it in Docker" are
mutually exclusive today.

The OpenAPI document is served at `/docs` (Swagger UI) and `/openapi.json`. It is **frozen** —
all three team members code against it. Changing it costs the other two people work: edit the
spec in `api/src/routes/` first, then tell the team.

## Data model and its live quirks

Eight tables: `user`, `hamsters`, `collection`, `tag`, `hamster_tag`, `pack_opening`,
`pack_opening_card`, `showcase_slot`.

**One card per Instagram post.** 288 posts, 280 cards after 8 were rejected by hand. Card id is
`uuid5(DNS_NAMESPACE, post.shortcode)`, so rebuilding the dataset is idempotent and never
orphans a collection. Earlier the pipeline made one card per *image*, which gave carousels
several cards sharing one like count — a single carousel produced 11 of 22 legendaries.

**`hamsters.url` is derived, never scraped:**
`https://www.instagram.com/p/<shortcode>/media/?size=l`. Unsigned, no expiry, resolved by
Instagram per request, so it never needs refreshing. It replaced signed
`scontent-*.cdninstagram.com` URLs that died after ~4 days. Up to 640×640 but usually 320×320.

> The CDN sends `cross-origin-resource-policy: same-origin`, so **browsers refuse these images
> cross-origin** — true of the old signed URLs too. Android/Coil is unaffected (CORP is a
> browser policy). Any web client must proxy through its own origin, as
> `scrapping/image_proxy.py` does for the Streamlit apps.

**`likes` is NULL on all 280 cards and needs an Instagram login.** Anonymous post metadata has
been refused since ~Nov 2026 — Instaloader 4.16 raises
`BadResponseException: Fetching Post metadata failed`, and `profile.get_posts()` fails too. So
`build_dataset.py --with-likes` needs `instaloader --login <throwaway-account>` plus
`INSTAGRAM_USER`; use a burner, scraping gets accounts banned. Rarity is therefore assigned via
a deterministic SHA-256 hash fallback (`--recompute-rarity`) at the exact 50/30/15/5% split
over 280 cards (`140/84/42/14`, common first) until `likes` are populated.

**Tags are dropped from scope** (issues #6/#7/#8 closed). `tag` and `hamster_tag` stay in the
schema, empty; `Hamster.tags` stays in the frozen contract and always serialises as `[]`, and
`?tag=` stays a valid query parameter. Nothing was removed, so the decision is reversible.

**Delete behaviour differs per table.** `collection` and `hamster_tag` cascade when a card is
deleted; `pack_opening_card` and `showcase_slot` are `NO ACTION` and will **block** the delete
once anyone owns or showcases that card.

## Writing scripts in this repo

Shell scripts follow `scripts/db-reset.sh`: `set -Eeuo pipefail`, `cd` to the repo root derived
from `BASH_SOURCE` so the caller's directory never matters, `--yes` to skip confirmation and
`--help` generated from the header comment, a `die()` that explains the fix rather than only the
failure, and destructive steps gated behind an explicit confirmation.

Python scripts in `scraping/` are standalone and take `--dry-run`. `scrapping/init_db.py`
exposes a shared `db` handle that **reconnects** — use `db.run(sql, params)` for a standalone
statement so it survives a `db-reset.sh` while an app is open, but keep `db.cursor.execute()`
inside a multi-statement transaction, where a retry would replay only the failed statement.

Comments in this codebase explain *why*, especially where a naive reading would get it wrong
(see the header of `scripts/db-reset.sh` or `scrapping/image_proxy.py`). Match that.

## Conventions

- [Conventional Commits](https://www.conventionalcommits.org/): `feat(api): …`, `fix(db): …`,
  `docs: …`, `chore: …`
- **Subject line only, no body and no trailer.** This includes no `Co-Authored-By` line.
- One commit per ticket as a rule, one branch per phase
- The GitHub issues are the backlog and the spec: 8 epics, ~70 tickets, labelled `phase:0`
  through `phase:3` and by owner — `owner:A` (backend/infra, most of EPIC-2 and EPIC-3),
  `owner:B` (Android auth + pack opening), `owner:C` (inventory + profile/showcase screens),
  `owner:D` (EPIC-1, the dataset). Acceptance criteria are meant to be checked off, not skimmed.
- Before picking up a ticket, check its `owner:` label. Phase 0 is merged into `main` (PR #71)
  except EPIC-1's like counts (#4, #5), which need an Instagram login and belong to `owner:D`.
- EPIC-2 (#9) and EPIC-3 (#15) stay open on purpose: their remaining exit criteria are
  cross-team confirmations, not work.
- `PATCH /me` writes a **strict allowlist** of five fields, built key by key — never `set(body)`
  and never a spread, or `{"pack_credit": 99}` gets written. zod stripping unknown keys is the
  first line of that defence, not the only one.
- Booster credits are **derived, not scheduled**: there is no cron job. `accrue` in
  `api/src/packs/accrual.ts` is the only copy of the formula, shared by `GET /me` (which never
  writes) and `POST /me/packs/open` (the only writer). Reimplementing it elsewhere makes the
  displayed timer disagree with the credit actually debited. It also returns the **new
  `last_accrual_at`**, which moves two different ways: `+ gained × interval` below the cap, so
  the leftover minutes stay banked, and `= now` at the cap, so time stops counting. Writing
  `last_accrual_at: new Date()` unconditionally is the bug that makes a player who refreshes
  every 9 minutes never receive a booster.
- The booster draw is **split in two halves**: `api/src/packs/draw.ts` holds the weight tables
  and is pure (no Kysely, no `db`), so the distribution is a unit test over 100 000 draws;
  `api/src/packs/cards.ts` turns a rarity into a card and takes the executor as a parameter so
  5.3 can pass its transaction. The randomness is **injected**, never `ORDER BY random()`, which
  is what lets a seeded generator replay a whole booster. `WEIGHTS_GUARANTEED` holds the raw
  weights `24/5/1`, not the rounded `80/17/3 %`. A booster may contain the same card twice, and
  cards already owned are not filtered out — both deliberate.
- `POST /me/packs/open` is **one transaction with a `forUpdate()` row lock on `"user"`**, in
  `api/src/packs/open-pack.ts`. Without the lock a double-tap opens two boosters on one credit
  and READ COMMITTED reports no error at all. `was_new` comes from the collection upsert's
  `RETURNING amount`, never from a prior SELECT, and `first_obtained_at` stays out of the
  `DO UPDATE`. Nothing that only shapes the response runs under the lock.
- A paginated list applies **one filter definition to both the page and its count**
  (`hamsterFilterClauses` in `api/src/catalogue/hamsters.ts`, shared with the collection query).
  An unfiltered `total` makes the Android infinite scroll ask for pages that do not exist. Order
  on `name` **and** `id`: card names are not unique, and without a stable order rows repeat or
  vanish between pages. Filter tags with `EXISTS`, never a join, or a card with two matching
  tags is counted twice.
- `GET /me/collection`'s `total_owned` is a `COUNT` of distinct cards and is **deliberately
  unfiltered**: it is half of a progress pair with `total_cards`, not a paging cursor — the
  opposite choice from `GET /hamsters`'s `total`, for the opposite reason. `SUM(amount)` there
  is the bug that displays "610 / 280". `sort=rarity` is **ascending**, because the Postgres
  enum is declared legendary-first.
- Completion lives once, in `getCompletion` (`api/src/catalogue/completion.ts`): one `LEFT JOIN`
  grouped by rarity, with the user id in the **join condition** (a `WHERE` there would drop the
  totals), `COUNT(DISTINCT hamster_id)` and never `SUM(amount)`, totals read from the table and
  never hard-coded, the four rarity keys always present at zero, and `Math.round(x*10)/10`
  rather than `toFixed(1)`, which returns a string.
- The showcase weights `1/3/10/30` live **only** in `api/src/showcase/score.ts`, and
  `computeShowcaseScore` is pure (no DB). `ultra-rare` carries a hyphen everywhere; a
  camelCase key makes the lookup `undefined` and ships a `NaN` score, so an unknown rarity
  throws instead. Max 270, and the score covers the filled slots only.
- `PUT /me/showcase` validates **everything before the transaction opens** (duplicate
  positions, the same card twice, ownership of all nine cards in one query). Catching
  `CARD_NOT_OWNED` mid-insert means the `DELETE` already ran. `DUPLICATE_CARD` answers the
  `showcase_slot_unique_card` constraint in advance, because letting Postgres raise it is a 500
  where the contract promises a 422. `DELETE /me/showcase/{position}` returns 204 with no body
  (the client refetches) and never touches the `collection` row — a slot is not a card.
- `GET /users/{pseudo}` is **public and reads the `user` table**, so its response is an
  allow-list built field by field (`api/src/showcase/profile.ts`) — never a row, never a
  spread. `tests/users-public.test.ts` asserts the raw body contains no `email`,
  `password_hash`, `pack_credit`, `last_accrual_at` or uuid; keep that test passing, it is the
  only thing standing between a pseudo and every player's email.
- Pseudos and emails are stored **lowercase** and a pseudo is `3–24` of `[a-zA-Z0-9_-]`, because
  the pseudo is the path segment of `GET /users/{pseudo}`. One definition, in
  `api/src/schemas/identity.ts`: use `normalisePseudo`/`normaliseEmail` at every write and at
  every lookup by value, never `toLowerCase()` by hand.
- The demo account is **seeded, not played**: `api/scripts/seed-demo.ts`
  (`npm run seed:demo`) writes `collection` / `showcase_slot` directly, because
  `POST /me/packs/open` is rate-limited by design and 224 cards through it would take hours.
  It must stay both **idempotent** (found by email and reused, purge inside the transaction
  before the rewrite, the argon2 hash kept while it verifies rather than recomputed — argon2
  salts) and **deterministic** (one fixed seed, never `ORDER BY random()`, `first_obtained_at`
  written explicitly instead of defaulting to `now()`), so two runs leave a byte-identical
  account and the 8.3 screenshots keep matching the screen. It verifies its own output through
  `getCompletion` and throws rather than leave a silently wrong demo. Targets 224/280 = 80 %,
  uneven on purpose (legendary 6/10): a demo at 100 % legendary has nothing left to show.
- **A test must never COMMIT a row to `hamsters`.** The suite runs one worker per file, so a
  card committed "just for a moment" is visible to every other file: `tests/completion.test.ts`
  used to insert a 281st card and `tests/me.test.ts`, which cross-checks `completion.total`
  against `count(*) where rarity is not null`, failed at random with 281 against 280. Insert
  inside a transaction and throw a sentinel to roll it back. For the same reason, a test that
  deletes a whole rarity tier must first clear `showcase_slot` and `pack_opening_card` in that
  same transaction: both reference `hamsters` with `NO ACTION`, so the delete is blocked by any
  account that showcases or has ever drawn such a card — the demo account, or any teammate who
  has played locally.
