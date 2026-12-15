<p align="center">
  <img src="docs/hamstermind.png" alt="Hamstermind" width="240">
</p>

<h1 align="center">Hamstermind</h1>

<p align="center"><i>A card game where every card is a hamster meme.</i></p>

---

## The game

You collect hamsters. There are **280 of them**, and they are drawings, not
photographs — one artist, one coherent set, each one a little different from
the last.

You do not buy them. A booster pack turns up **every ten minutes**, up to five
waiting for you, so the only currency is patience. Opening one gives you five
cards, turned over one at a time. Most of them you already have, and the app
says so — a duplicate is not a loss, it is the thing that makes the one you
have never seen worth the wait.

Four tiers, from common to legendary. The odds are in your favour for nothing:
seventy cards in a hundred are common, one is legendary. The last card of every
pack is drawn from a better table, so a pack always carries something — but
"something" is usually a rare.

What you are working towards is the **catalogue**: all 280, with the ones you
are missing greyed out, so the gap is always visible. And a **showcase** —
nine slots, three by three, the cards you want other people to see. It has a
score, weighted by rarity, out of 270. Give it a title. Anyone can look at
yours by name, and you can look at theirs.

<p align="center">
  <img src="docs/screens/home.jpg" width="200" alt="The home screen">
  <img src="docs/screens/reveal.jpg" width="200" alt="Five cards from one booster">
  <img src="docs/screens/collection.jpg" width="200" alt="The collection">
  <img src="docs/screens/profile.jpg" width="200" alt="A profile and its showcase">
</p>

## The cards

All 280 drawings are by **[@almarts27](https://www.instagram.com/almarts27/)**.
She is credited by name inside the app, on the card page, and every card links
back to the post it came from. The app stores **no copy of the artwork** — the
images are loaded from Instagram's own permanent links, so the views stay with
her.

The catalogue was built from 288 posts; eight were rejected by hand. One post
makes exactly one card, which is why rebuilding the dataset never shuffles
anybody's collection.

## The rules, exactly

Everything below is in the code, in one place each, not scattered:

| | |
|---|---|
| A pack | 5 cards: four drawn at **70 / 24 / 5 / 1 %**, the fifth at **24 / 5 / 1** so it is rare or better |
| Boosters | one every **10 minutes**, at most **5** in the bank — derived from a timestamp, never a cron job |
| Duplicates | kept and counted; a pack never filters out what you own |
| The catalogue | 280 cards — **140 common, 84 rare, 42 ultra-rare, 14 legendary** |
| The showcase | 9 slots, scored **1 / 3 / 10 / 30** by rarity, **270** at most |

> The booster interval is a setting (`PACK_INTERVAL_MS`). `api/.env.example`
> ships **30 seconds** so you are not waiting around while you work; the
> default in code is the real ten minutes.

## Try it

[**`release/`**](release/) holds an installable APK and the three commands that
go with it. It expects the backend on the same machine — the rest of this file
is how to get that running.

## What is in this repository

- **[`android/`](android/README.md)** — the app: Kotlin, Jetpack Compose, MVVM
- **[`api/`](api/README.md)** — the REST API: TypeScript, Hono, Kysely, 12 endpoints
- **[`database/`](database/)** — PostgreSQL: 8 tables, and the seed CSV that fills them
- **[`scraping/`](scraping/)** and **[`scrapping/`](scrapping/)** — the Python that built and curates the card set
- **[`release/`](release/)** — the APK
- the **GitHub issues** hold the backlog: 8 epics, 60 tickets
- the live API contract is served on `/docs` once the server is up

## Prerequisites

| | Version | For |
|---|---|---|
| Docker + Compose | any recent | PostgreSQL |
| Node | **22 LTS** | the API |
| Python | 3.10+ | the `scrapping/` tooling |

## Getting started

```bash
git clone <repo> && cd Hamstermind

cp database/.env.example database/.env
cp api/.env.example api/.env

docker compose up -d        # postgres, then the API once postgres is healthy
```

That is the whole backend. `JWT_SECRET` comes from `api/.env`, so the copy is
not optional: without it the `api` container exits 1 naming the variable.

**To write backend code**, run the API from your machine instead — it reloads on
save, where the container needs a rebuild:

```bash
docker compose up -d db     # postgres only
cd api && npm install && npm run dev
```

Check it:

```bash
curl localhost:3000/health      # {"status":"ok"}
curl localhost:3000/health/db   # {"status":"ok","database":"reachable"}
open http://localhost:3000/docs # the API contract, in Swagger UI
```

Check the database:

```bash
docker compose exec db psql -U root -d hamstermind_db -c '\dt'
docker compose exec db psql -U root -d hamstermind_db -c 'select count(*) from "hamsters";'
```

### Working on Android? You do not need Postgres

```bash
cd api && MOCK=1 npm run dev
```

Serves fixtures for the 12 endpoints without touching Postgres. From the
emulator the base URL is **`http://10.0.2.2:3000`**, not `localhost:3000` —
`localhost` inside an emulator is the emulator. Triggers for every error case
are listed in
[`api/README.md`](api/README.md#mock-mode--start-here-if-you-are-on-android).

The app itself lives in `android/`. Open **that folder** in Android Studio, not
the repository root, and read [`android/README.md`](android/README.md) first —
it documents the build decisions and three build errors whose messages point
somewhere other than the cause.

```bash
cd android
echo "sdk.dir=$HOME/Android/Sdk" > local.properties   # unless Studio wrote it
./gradlew assembleDebug
./gradlew installDebug     # needs a running AVD on API 26 or newer
```

Debug builds are allowed to use plain HTTP to `10.0.2.2` and `localhost`
only — that is `app/src/debug/res/xml/network_security_config.xml`, and it is
absent from release builds.

## ⚠️ The trap that costs half a day

**If a change to the SQL or the CSV seems to be ignored, it is because the
volume already exists.**

`docker-compose.yaml` mounts `./database/scripts` into
`/docker-entrypoint-initdb.d`. The `postgres` image runs the contents of that
folder **only once**, when it initialises an empty data directory. Once the
`hamstermind_pgdata` volume exists, editing `00_schemas.sql`, `01_fill.sql` or
`database/data/hamsters.csv` changes nothing at all.

The symptom is the worst possible one: the database starts normally, with no
error, holding the old content.

**None of these replay the scripts:**

```bash
docker compose restart          # no
docker compose down && up       # no — the volume survives
docker compose up --build       # no
docker compose up --force-recreate   # no
```

**Only this does**, because it deletes the volume:

```bash
./scripts/db-reset.sh            # or, by hand:
docker compose down -v && docker compose up -d
```

> `docker compose down -v` **destroys everything entered by hand** — deleted
> cards, renamed cards, edited descriptions — because all of it lives only in
> the database until the seed CSV is re-exported. Export before you reset, see
> [Using the database](#using-the-database).
>
> Also: `docker volume rm pgdata` fails with "no such volume". Compose prefixes
> it with the project name, so it is `hamstermind-leo_pgdata` in a checkout
> named `Hamstermind-leo`. Just use `docker compose down -v`.

`docker-compose.yaml` declares `restart: always`, so a `docker stop` on the
container brings it straight back. Only ever use the `docker compose` commands.

## Using the database

### Connecting

```bash
# a one-off query
docker compose exec -T db psql -U root -d hamstermind_db -c 'SELECT count(*) FROM "hamsters";'

# an interactive session
docker compose exec db psql -U root -d hamstermind_db

# from your own machine (the port is published), or from any other container on
# the `backend` network, where the host is `db` and not `localhost`
psql postgresql://root:root@localhost:5432/hamstermind_db
```

Table names are lowercase but `"user"` is a reserved word, so **quote it** —
and quoting one table means quoting them all for consistency:
`SELECT * FROM "user";`.

### What is in it

| Table | Holds |
|---|---|
| `hamsters` | the 280 cards: name, description, artist, image link, post link, rarity, likes |
| `user` | accounts — `pseudo`, `email`, `password_hash` (argon2) |
| `collection` | who owns which card, and how many copies (`amount`) |
| `pack_opening` / `pack_opening_card` | the history of booster draws |
| `showcase_slot` | each player's 3×3 showcase, 9 rows per user |
| `tag` / `hamster_tag` | **empty by design** — tags are out of scope |

```sql
SELECT rarity, count(*) FROM "hamsters" GROUP BY rarity ORDER BY rarity;
SELECT count(*) FROM "hamsters" WHERE likes IS NULL;      -- 280: needs a login
SELECT source, count(*) FROM "hamsters"                   -- must return 0 rows
  GROUP BY source HAVING count(*) > 1;
```

### ⚠️ The database is disposable — the CSV is the data

`database/data/hamsters.csv` is what `01_fill.sql` loads, and
`scripts/db-reset.sh` reloads it from scratch. So **anything you change in the
database is temporary** until you export it. Delete a card, reset, and it comes
straight back.

Three steps make a change permanent:

```bash
# 1. change the data — the Streamlit apps, or plain SQL

# 2. export the table over the seed file
docker compose exec -T db psql -U root -d hamstermind_db \
  -c "COPY (SELECT id,name,description,artist,url,source,rarity,likes FROM \"hamsters\" ORDER BY id)
      TO STDOUT WITH CSV HEADER" > database/data/hamsters.csv

# 3. commit it, so no teammate repeats the work
git add database/data/hamsters.csv scripts/db-reset.sh && git commit -m "chore(data): ..."
```

`scrapping/app.py` has a **📤 Export seed CSV** button that does step 2 and
updates `EXPECTED_CARDS` for you, and its header shows the live count next to
the seed count so you can see at a glance whether you still owe an export.

Always export **through Postgres** (`COPY … TO STDOUT`), never by building CSV
text yourself: the captions are multi-line and have to stay correctly quoted.

Two useful consequences of this design:

- `./scripts/db-reset.sh` is a reliable **undo** — it returns you to the last
  exported state, as long as you have not exported since.
- once you *do* export, that state becomes the new baseline. So export only when
  you are happy with the change.

### One database per checkout

Compose names volumes after the directory, so a clone in `Hamstermind-leo/` uses
`hamstermind-leo_pgdata` while one in `Hamstermind/` uses `hamstermind_pgdata`.
They are **separate databases** seeded from each checkout's own CSV, and a
`down -v` in one never touches the other. Two checkouts cannot run at the same
time, though — both publish port 5432.

## Resetting the database

`scripts/db-reset.sh` is **the** way to start over. It is the sequence above
plus the two steps everybody forgets:

```bash
./scripts/db-reset.sh          # asks for confirmation
./scripts/db-reset.sh --yes    # for scripts
```

```
1/4 removing the containers and the volume
2/4 starting postgres
3/4 waiting for the schema and the seed (up to 120s)
4/4 verifying

OK — 8 tables, 280 cards (140/84/42/14)
```

> **It destroys everything entered by hand** — deleted cards, renamed cards,
> edited descriptions — because all of that lives only in the database until the
> seed CSV is re-exported. That is what the confirmation prompt is for.
> **Export before you reset**, see [Using the database](#using-the-database).

What it does that a hand-typed `down -v && up -d` does not:

- it **waits for the load to actually finish**. `docker compose ps` reports the
  container up long before `initdb`, `00_schemas.sql` and the `COPY` are done,
  and `pg_isready` answers OK too early as well — postgres runs a temporary
  internal server to execute the init scripts. The script waits on
  `SELECT count(*) FROM "hamsters"` succeeding instead
- it refuses to run without `database/.env`, before destroying anything
- it fails loudly on **0 cards loaded** and on a missing table, instead of
  printing OK over a broken database
- exit code 0 on success, non-zero on any failure — usable from another script

`EXPECTED_CARDS=280 ./scripts/db-reset.sh` overrides the expected count; a
mismatch is a warning, zero is an error.

## After changing the schema

Three commands, in this order, every time:

```bash
./scripts/db-reset.sh --yes                      # replay 00_schemas.sql
cd api && npm run db:types                       # regenerate the TS types
git add database/scripts/00_schemas.sql api/src/db-types.ts
```

The reset is not optional: `kysely-codegen` introspects the **running**
database, so without it you regenerate the old schema and nothing warns you.
The SQL is the source of truth; the TypeScript types are generated from it,
never the other way round.

Verify the result:

```bash
docker compose exec -T db psql -U root -d hamstermind_db < database/checks/check-schema.sql
docker compose exec -T db psql -U root -d hamstermind_db < database/checks/check-constraints.sql
```

The first prints a PASS/FAIL table of the expected tables, columns, indexes and
constraints. The second exercises the constraints for real — cascading account
deletion, the showcase `CHECK`, duplicate pseudos — inside a transaction that it
rolls back, so it is safe to run against data.

These live in `database/checks/`, **not** in `database/scripts/`: anything in
that folder gets executed at initialisation.

## The API

```bash
cd api
npm run dev        # tsx watch, reloads on save
npm test           # vitest
npm run typecheck  # tsc over src/, tests/ and scripts/
npm run build      # -> dist/
npm run db:types   # regenerate the types from the database
npm run seed:demo  # the pre-played demo account, see below
```

The server **refuses to start** on an invalid environment and tells you which
variable is wrong. `JWT_SECRET` needs 32 characters minimum.

Every endpoint except `/auth/register`, `/auth/login`, `GET /users/{pseudo}` and
the health and docs routes needs `Authorization: Bearer <token>`, and answers
401 without one — in mock mode too. The payload, the 30-day lifetime and the
full allowlist are in
[`api/README.md`](api/README.md#authentication).

## The demo account

A freshly registered account has an empty inventory, an empty showcase and 0 %
completion, which shows none of the work. `npm run seed:demo` writes an account
that has already been played:

| | |
|---|---|
| **email** | `demo@hamstermind.local` |
| **password** | `hamstermind-demo` |
| **pseudo** | `demo`, so the public profile is `GET /users/demo` |

```bash
cd api && npm run seed:demo
```

224 of the 280 cards (**80 %**), deliberately uneven across rarities —
legendary 6/14, ultra-rare 28/42 — so the per-rarity bars are worth looking at;
32 cards held in 5 copies or more, up to `x9`, so duplicate badges show; a
nine-card showcase titled "Pick of the litter" scoring 163 of 270; and 3 pack
credits, so a booster can be opened in the first seconds of the demo.

The password is published here on purpose: a local database and a school
project, with no real secret at stake. It is still stored as an argon2id hash
like any other account — the schema never learns that plaintext is acceptable.

**Safe to run again.** The account is found by email and reused, its
collection, showcase and pack history are purged and rewritten in one
transaction, and every draw comes from a fixed seed. Two consecutive runs leave
a byte-identical account, down to `first_obtained_at` — which is what keeps the
demo screenshots matching the screen on the day. It needs the 280 cards to be
loaded already: it gives one account a history, it does not replace
`01_fill.sql`.

To watch the booster timer during a demo, set `PACK_INTERVAL_MS=30000` in
`api/.env` (30 s instead of the real 10 min) and restart the API. The credit
cap stays at 5 whatever the interval.

## Python tooling

```bash
python3 -m venv .venv && source .venv/bin/activate
pip install -r scrapping/requirements.txt
```

| Script | What it does |
|---|---|
| `scraping/build_dataset.py` | **the dataset script.** One card per post, `uuid5` ids, derived image links |
| `scrapping/main.py` | the legacy scraper, superseded by `build_dataset.py` |
| `scrapping/add_rarity.py` | legacy: ranks by likes and assigns the four tiers |
| `scrapping/app.py` | Streamlit, bulk card deletion |
| `scrapping/app_modify_name_and_desc.py` | Streamlit, edit names and descriptions |

```bash
python3 scraping/build_dataset.py --dry-run     # show what would change
python3 scraping/build_dataset.py               # apply; no network needed
python3 scraping/build_dataset.py --with-likes  # also refresh likes (needs a login, see below)
```

> **`scrapping/init_db.py` has the credentials hardcoded**
> (`hamstermind_db` / `root` / `root`). They must stay consistent with
> `database/.env`, otherwise every script in the folder fails with
> `password authentication failed for user "root"` — an error nobody traces back
> to a `.env`.

### Images: permanent links, still not stored

The images are **not stored**, and the links **no longer expire**. `hamsters.url`
holds a link derived from the post shortcode:

```
https://www.instagram.com/p/<shortcode>/media/?size=l
```

It carries no signature and no expiry — Instagram resolves it to the current CDN
image on every request. So there is nothing to refresh and no cadence to keep up
with.

Resolution is **up to 640×640 but usually 320×320** (~12 KB): `size=l` serves 640
only for posts that have a 640 version and silently falls back to 320 otherwise.
Measured on 12 random cards: 12/12 at 320×320. Fine for a grid, soft on a
full-width detail page, and there is no way to ask for more through this
endpoint.

> ⚠️ **Browsers will not display these images cross-origin.** The CDN sets
> `cross-origin-resource-policy: same-origin`, so an `<img src="…cdninstagram…">`
> on a page served from anywhere else is blocked by the browser — the request
> returns 200 and Chrome refuses to render it. Verified in headless Chromium:
> both the derived link and a freshly signed CDN URL come back BLOCKED, so this
> is a property of the CDN and not of the derived form.
>
> - **Android is unaffected.** CORP is enforced by browsers only; Coil and
>   OkHttp ignore it. This is what makes "never store the images" workable.
> - **The Streamlit tools fetch the bytes server-side** and hand them to
>   `st.image()`, so they are served from Streamlit's own origin. See
>   `scrapping/image_proxy.py`.
> - Any future web front end needs the same treatment: proxy through your own
>   origin, do not hotlink.

This replaced the signed `scontent-*.cdninstagram.com` URLs the column used to
hold. Those lived about four days and then every image went grey, and refreshing
them is no longer possible anyway: see the Instaloader note below.

Two things this does not promise:

- `/p/<shortcode>/media/` is an **undocumented** endpoint. If Meta removes it,
  recovery is a format string plus a re-export, not a re-scrape — the shortcode
  lives in `hamsters.source`. Spot-checked 68 cards → HTTP 200, and 328 consecutive
  requests from one IP drew no rate limiting.
- A post the artist **deletes** loses its image for good. The app shows a
  placeholder and the card count drifts below 280. This is expected.

Cards are identified by `uuid5(DNS, shortcode)`, so re-running the dataset script
produces the same ids and never orphans anyone's collection.

> ⚠️ **`likes` needs an Instagram login as of November 2026.** Anonymous post
> metadata requests are refused — Instaloader 4.16 raises
> `BadResponseException: Fetching Post metadata failed` for every shortcode. So
> `build_dataset.py --with-likes` needs `instaloader --login <account>` to have
> been run first, with `INSTAGRAM_USER` set. Use a throwaway account: scraping
> gets accounts banned. Without it, `likes` stays NULL and rarity keeps whatever
> tiers it already had.

## Conventions

- **[Conventional Commits](https://www.conventionalcommits.org/)**:
  `feat(api): ...`, `fix(db): ...`, `docs: ...`, `chore: ...`
- **Subject line only**, no body and no trailer:
  `<type>(<scope>): <imperative, lowercase, no period>`
- **One commit per ticket** as a rule, and one branch per phase
- The ticket is the spec. Acceptance criteria are meant to be checked off, not
  skimmed
- Changing the API contract costs the other two people work: it goes through
  the spec in `api/src/routes/` first, then a word to the team
