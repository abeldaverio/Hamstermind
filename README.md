# Hamstermind

A gacha card-collecting game. The cards are hamster memes by
**[@almarts27](https://www.instagram.com/almarts27/)**, and a card's rarity is
derived from the real number of likes on its Instagram post.

Android app in Kotlin/Compose, REST API in TypeScript, PostgreSQL. Course
project for ADMD, Chung-Ang University.

- **[`api/README.md`](api/README.md)** — the API: contract, error format, mock mode
- the **GitHub issues** of this repository hold the backlog: 8 epics, 60 tickets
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

### Working on Android? You do not need any of this

```bash
cd api && MOCK=1 npm run dev
```

Serves fixtures for the 12 endpoints without touching Postgres. From the
emulator the base URL is **`http://10.0.2.2:3000`**, not `localhost:3000`.
Triggers for every error case are listed in
[`api/README.md`](api/README.md#mock-mode--start-here-if-you-are-on-android).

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

> `docker compose down -v` **destroys everything entered by hand**, including
> the card tagging, which lives only in the database. Export before you reset
> (issue 1.2).
>
> Also: `docker volume rm pgdata` fails with "no such volume". Compose prefixes
> it with the project name — it is `hamstermind_pgdata`. Just use
> `docker compose down -v`.

`docker-compose.yaml` declares `restart: always`, so a `docker stop` on the
container brings it straight back. Only ever use the `docker compose` commands.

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

OK — 8 tables, 450 cards (226/135/67/22)
```

> **It destroys everything entered by hand**, the card tagging included, which
> lives only in the database. That is what the confirmation prompt is for.
> Export before you reset.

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
npm run typecheck  # tsc over src/ and tests/
npm run build      # -> dist/
npm run db:types   # regenerate the types from the database
```

The server **refuses to start** on an invalid environment and tells you which
variable is wrong. `JWT_SECRET` needs 32 characters minimum.

Every endpoint except `/auth/register`, `/auth/login`, `GET /users/{pseudo}` and
the health and docs routes needs `Authorization: Bearer <token>`, and answers
401 without one — in mock mode too. The payload, the 30-day lifetime and the
full allowlist are in
[`api/README.md`](api/README.md#authentication).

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
