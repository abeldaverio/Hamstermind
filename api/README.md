# Hamstermind API

REST API for the Hamstermind Android app. Hono + Kysely + PostgreSQL, TypeScript
in strict mode.

The 12-endpoint contract is served live on `/docs` once the server is running.
The ticket backlog lives in this repository's GitHub issues.

## Getting started

```bash
# 1. the database must be up (from the repository root)
cp database/.env.example database/.env     # first time only
docker compose up -d

# 2. the API
cd api
cp .env.example .env                       # first time only
npm install
npm run dev
```

Check it:

```bash
curl localhost:3000/health     # -> {"status":"ok"}
```

## npm scripts

| Script | What it does |
|---|---|
| `npm run dev` | `tsx watch src/index.ts` — reloads on save |
| `npm run build` | `tsc` → `dist/` |
| `npm start` | runs the compiled build |
| `npm test` | `vitest run` |
| `npm run typecheck` | `tsc --noEmit`, no output written |
| `npm run db:types` | regenerates `src/db-types.ts` from the live database |

`npm run db:types` reads the **actual** database, not the SQL files. The SQL is
the source of truth for the schema, the TypeScript types are generated from it,
never the other way round.

### After any change to `database/scripts/00_schemas.sql`

Three commands, in this order, every time:

```bash
docker compose down -v && docker compose up -d   # from the repository root
cd api && npm run db:types
git add database/scripts/00_schemas.sql api/src/db-types.ts
```

The reset is not optional. `kysely-codegen` introspects the running database, so
against a volume that was never reset it happily regenerates the **old** schema
— and nothing warns you. Stale generated types keep compiling for as long as you
do not touch the columns that moved, which is exactly what makes the failure
expensive.

Commit the generated file. An empty diff after regenerating is the proof you are
up to date.

`src/db-types.assertions.ts` guards this: it holds compile-time assertions that
fail the build if the generated types weaken (`rarity` degrading to `string`, the
`password` column coming back). It has no runtime effect.

## Environment

Six variables, validated once at startup by `src/env.ts`.

| Variable | Default | Notes |
|---|---|---|
| `DATABASE_URL` | — | `localhost:5432` from your machine, `db:5432` from a container |
| `JWT_SECRET` | — | **32 characters minimum** |
| `PACK_INTERVAL_MS` | `600000` | 10 min in game, `30000` for the demo |
| `PORT` | `3000` | |
| `NODE_ENV` | `development` | `test` stops the server from binding a port |
| `MOCK` | unset | `1` serves fixtures. Refused when `NODE_ENV=production` |

**The server refuses to start on an invalid environment.** It prints which
variables are wrong and exits 1 — it never listens in a degraded state. Signing
JWTs with an `undefined` secret works fine and only surfaces as "nobody can log
in" much later, far from the cause.

`npm run dev` and `npm start` load `.env` through Node's own
`--env-file-if-exists`, so no dotenv dependency.

## Running in Docker

From the repository root, one command brings up Postgres **and** the API:

```bash
docker compose up -d        # db, then api once db is healthy
curl localhost:3000/health
```

`JWT_SECRET` is read from `api/.env`, which Compose loads with
`required: false`. Without that file the `api` container exits 1 naming the
missing variable rather than starting in a broken state — so the first run is
still `cp .env.example .env`.

`DATABASE_URL`, `NODE_ENV` and `PORT` are set in `docker-compose.yaml` and
**override** `api/.env` on purpose: your file says `localhost:5432`, and
`localhost` inside a container is the container itself. In Compose the database
is `db:5432`.

| | `npm run dev` | `docker compose up` |
|---|---|---|
| Reloads on save | yes | no, rebuild with `--build` |
| `DATABASE_URL` host | `localhost:5432` | `db:5432` |
| Needs Node 22 locally | yes | no |
| Waits for Postgres | no | yes, `condition: service_healthy` |

Use `npm run dev` to write backend code, `docker compose up` to hand someone a
working backend.

Two things to know:

- The image is **`node:22`, not `node:22-alpine`**. `@node-rs/argon2` is a
  native module and its prebuilt binary does not load on musl — and it fails on
  the *first hash*, so on the first registration, not at build time.
- `api` declares `restart: unless-stopped`. A configuration error therefore
  **restart-loops**: the container exits 1, comes back, exits 1. The message is
  in `docker compose logs api`, repeated. That is the trade for a container that
  survives a reboot before the demo.

### From the Android emulator

The emulator has its **own** `localhost` — the virtual phone's, not your
machine's. The host is reachable at **`10.0.2.2`**:

```kotlin
const val BASE_URL = "http://10.0.2.2:3000/"   // the trailing / is required
```

On a **physical device over Wi-Fi** it is your machine's local IP instead
(`ip addr`), and port 3000 has to be open in the firewall — on Fedora:

```bash
sudo firewall-cmd --add-port=3000/tcp          # add --permanent to keep it
```

Android also **blocks cleartext HTTP** since API 28, with no explicit message.
`android/app/src/main/res/xml/network_security_config.xml` has to allow
cleartext for `10.0.2.2`, referenced from the manifest (issue 4.4).

If `docker compose up` fails on port 5432, it is a local Postgres already
holding it. Stop it, or drop the `ports` mapping of `db` — nothing outside the
`backend` network needs it except the `scrapping/` scripts.

## Health endpoints

| Endpoint | Meaning |
|---|---|
| `GET /health` | the API is up. Touches nothing, answers even with Postgres down |
| `GET /health/db` | the pool actually reaches Postgres. 503 if not |

They are split on purpose: one tells you the process is alive, the other tells
you the database is reachable. A single endpoint doing both cannot distinguish
the two failures.

## Authentication

A bearer JWT, HS256, signed with `JWT_SECRET`. `src/middleware/auth.ts` verifies
it; `src/auth/token.ts` signs and reads it.

```
Authorization: Bearer <token>
```

The scheme is matched **case-insensitively** (`bearer abc` works): RFC 7235 says
it is, and rejecting it would be a 401 that no client log explains.

### The payload, and nothing else

```json
{ "sub": "<user id>", "pseudo": "gauthier", "iat": 1764200000, "exp": 1766792000 }
```

Four claims. **No email, no `pack_credit`, no role.** A JWT is readable by
anyone holding it — it is signed, not encrypted — and a mutable value baked into
a token is wrong the moment after it is signed.

**Lifetime: 30 days.** There is no refresh token in scope, and making a player
log in again every week on a school project is pure friction. A token expiring
mid-session is handled on the app side (issue 4.8). Changing `JWT_SECRET`
invalidates every token already issued.

### Public routes — the allowlist

| Method | Path |
|---|---|
| `POST` | `/auth/register` |
| `POST` | `/auth/login` |
| `GET` | `/users/{pseudo}` |
| `GET` | `/health`, `/health/db` |
| `GET` | `/openapi.json`, `/docs` |

**Everything else needs a token**, including routes added in a later epic: the
middleware is registered on `'*'` before any route, so a new endpoint is
protected from the moment it is mounted. Listing the protected prefixes instead
would make every new route public until someone remembered to add it — and an
endpoint that reads a user id from the request body lets anyone open anyone
else's packs.

The method is part of the rule: `POST /auth/login` is public, `GET /auth/login`
is not.

### What a failure looks like

Every case — no header, a malformed header, a bad signature, an expired token, a
token signed with another secret — is the same answer:

```
401 {"code":"INVALID_CREDENTIALS","message":"Invalid or expired token."}
```

**Nothing in this API ever returns 403.** There are no roles and no permissions,
so a 403 branch on the Android side would be dead code. One branch, on 401: drop
the stored token and go back to the login screen.

A jose rejection is never allowed to escape. It would reach `app.onError` and
come out as a 500, and the app would show a server outage where it should show
"please log in again".

> An **unknown path without a token answers 401, not 404** — the middleware runs
> before routing resolves. With a valid token the same path answers
> `404 NOT_FOUND` as documented. Worth knowing when a typo'd URL gives you an
> unexpected 401.

### Identity: the rules on `pseudo` and `email`

Settled in issue 4.1 and enforced by `src/schemas/identity.ts`, which is the
single definition the register body, the `PATCH /me` body and the
`/users/{pseudo}` path parameter all import. The rules are visible in
`/openapi.json`, so a generated client enforces them too.

| Field | Rule |
|---|---|
| `pseudo` | 3–24 characters, `^[a-zA-Z0-9_-]+$` |
| `email` | email format, 255 characters max (the column width) |
| `password` | 8 characters minimum, 200 max, no complexity rule |

**The pseudo is restricted because it is a URL.** It is the path segment of
`GET /users/{pseudo}`; a pseudo holding a space, a `/` or a `.` would be an
account whose public profile nobody can open. The rule lives at the two places a
pseudo is written rather than being escaped at every place one is read.

**Both are stored lowercase, so neither is case-sensitive.** Postgres's `UNIQUE`
is case-sensitive, so without normalising, `Gauthier` and `gauthier` are two
accounts with two public profiles and `GET /users/Gauthier` answers 404 to the
holder of `gauthier`. The same applies to the email, which is what login looks
an account up by: registering as `A@b.com` and then failing to log in as
`a@b.com` is the same bug. The cost is that a pseudo cannot keep its capitals —
`MiXeD` comes back as `mixed` in the 201 response, not silently later.

Consequences for the Android side: display the `pseudo` the API returns, not the
one that was typed, and there is no need to lowercase anything before sending.

### Booster credits are derived, never scheduled

There is **no cron job in this project**. `user.pack_credit` is a stock and
`user.last_accrual_at` is its anchor; the credits a player actually has are
computed per request from those two columns by `accrue`
(`src/packs/accrual.ts`), which is the only copy of the formula. `accrue` takes
the clock and the interval as parameters and reads neither — `computeAccrual`
is the one-line wrapper that supplies `PACK_INTERVAL_MS` and `new Date()`.

```
gained  = floor((now - last_accrual_at) / PACK_INTERVAL_MS)
credit  = min(10, pack_credit + gained)
next_pack_in_seconds = 0 at the cap, else the remainder of the interval
```

`PACK_INTERVAL_MS` is **30 000 in `.env.example`** — 30 seconds, so a demo does
not stall. The cap is 5 (`PACK_CREDIT_CAP`, `src/packs/accrual.ts`).

**The anchor it hands back is the whole subtlety**, and it moves two different
ways:

| situation | new `last_accrual_at` | why |
|---|---|---|
| below the cap | `last_accrual_at + gained × interval` | the leftover minutes stay banked |
| at the cap | `now` | at the cap, time stops counting |

Below the cap, advancing to `now` would be the project's worst bug: at 25
minutes with a 10-minute interval the player has earned 2 credits and banked 5
minutes towards the third, and resetting the anchor steals those 5 minutes on
*every request* — somebody who refreshes every 9 minutes would never receive a
single booster. It is invisible in a test that jumps from exactly 10 minutes to
exactly 10 minutes.

At the cap it is the opposite: keeping the overflow would mean that three hours
away, one opening, and the stock refills instantly. Both cases live in the same
function, which is why `accrue` returns the anchor instead of leaving each
caller to guess it.

**`GET /me` never writes.** It applies the accrual to what it returns,
*including* that new anchor, and throws the anchor away. So `pack_credit` in the
database stays at whatever was last *spent* down to. Only
`POST /me/packs/open` (issue 5.3) persists those two columns, under the row
lock.

Consequence for Android: `pack_credit` from `GET /me` can be higher than the
value a `select` shows, and that is correct. A timer at `0` with
`next_pack_in_seconds = 0` means the cap, not a bug.

### How a booster is drawn

Five cards, and the rule is split in two halves on purpose.

`src/packs/draw.ts` is **pure and knows nothing about Postgres** — that is what
makes 100 000 draws a unit test instead of a load test. It holds the two weight
tables and turns a random number into a rarity:

| slot | table | distribution |
|---|---|---|
| cards 1–4 | `WEIGHTS_NORMAL` | common 70 % · rare 24 % · ultra-rare 5 % · legendary 1 % |
| card 5 | `WEIGHTS_GUARANTEED` | rare 80 % · ultra-rare 16.7 % · legendary 3.3 % |

`WEIGHTS_GUARANTEED` stores the **raw** weights `24 / 5 / 1`, not those
percentages: renormalised over 30 they *are* 80 / 16.67 / 3.33 %, whereas
hard-coding `80 / 17 / 3` shifts probability between tiers by a rounding nobody
would ever see on a legendary. The guaranteed card is **last** in the array
because B reveals them in order and the best one should close the animation.

`src/packs/cards.ts` is the half that needs a connection. Every function there
takes the executor as a parameter (`db` or 5.3's transaction) and never reaches
for the global handle. `pickRandomByRarity` picks the card with the **injected
`rng`**, not with `ORDER BY random()`:

```sql
with pool as (select id, row_number() over (order by id) - 1 as n,
                     count(*) over () as total
                from hamsters where rarity = $1)
select id from pool where n = floor($2::double precision * total)::bigint
```

One round trip, no sort of the whole tier, and — the real reason — a seeded
generator replays an entire booster card for card, so a bad draw can be
reproduced instead of argued about. No per-rarity count is cached at startup:
that would be faster and would quietly break the first time `db-reset.sh`
loaded a CSV with a different number of cards.

Two decisions that look like bugs and are not:

- **The same card can come up twice in one booster.** Standard gacha behaviour,
  no rejection loop to write, and duplicates are displayed anyway (`×7`), so
  5.3 simply adds 2 to `amount`.
- **Cards you already own are not filtered out.** There is no mercy rule, and a
  player at 100 % completion must still be able to open a pack.

### Reading the catalogue

`GET /hamsters` is paginated because it has to be, not as an optimisation: 280
cards in one response is several hundred kilobytes for Android to deserialise
before it can draw anything, followed by 280 simultaneous image loads. The
`page_size <= 100` cap lives in the zod schema, so it is visible in
`/openapi.json` to the client rather than hidden in a handler.

Three things the query gets right and a naive one does not:

- **`ORDER BY name, id`.** Without an explicit order PostgreSQL promises nothing
  between two queries, so cards appear twice or vanish between `page=1` and
  `page=2`. `id` is the tie-breaker because the generated card names are *not*
  unique.
- **`total` is the filtered count**, computed by the same filter function as the
  page. Always returning 280 makes the Android infinite scroll (6.6) keep asking
  for pages that do not exist.
- **The tags come back in the same query**, as a correlated `array_agg`
  subquery, not one query per card — and the `tag` filter is an `EXISTS`, not a
  join, because a card carrying two matching tags would come back twice through
  a join and be counted twice in `total`.

A page past the end is `200` with `items: []`, never a `404`: the client stops on
an empty page and would read an error as a network failure.

Two things about the data itself, both of which would be a `500` if the contract
had been written optimistically:

- **`likes` is `NULL` on all 280 cards** until EPIC-1 runs with an Instagram
  login (issue #4), so the field is nullable in the schema.
- **`tags` is `[]` on all 280 cards.** Tags are out of scope (issues #6/#7/#8
  closed) and both tables are empty. The aggregation above is real rather than a
  hardcoded `[]`, so the decision stays reversible, and `?tag=` remains a valid
  parameter that simply matches nothing.

### Writing the showcase

`PUT /me/showcase` is a **full replacement**: what the client sends *is* the
showcase afterwards, and a position absent from the array becomes empty. That
makes it idempotent, testable in one request, and it relieves the app of
computing diffs or holding an intermediate state. There is no `showcase` table —
one showcase per player, so `showcase_slot(user_id, position, hamster_id)` is
enough and the title lives on `user.showcase_title`.

**Every check happens before the transaction writes anything**, in this order:

| check | answer |
|---|---|
| two slots at the same position | `422 DUPLICATE_POSITION` |
| the same card in two positions | `422 DUPLICATE_CARD` |
| a card the player does not own | `422 CARD_NOT_OWNED`, naming the card |
| then, and only then | `UPDATE` title · `DELETE` slots · multi-row `INSERT` |

Validating up front is the point. Catching `CARD_NOT_OWNED` halfway through the
inserts means the `DELETE` has already run; the rollback saves the data, but
only if the throw really happens inside the transaction — so the ownership of
all nine cards is checked in **one** query before it opens. A test asserts that
after a `422` the previous slots *and* the previous title are still there,
reading the database rather than resending the body.

`DUPLICATE_CARD` is the constraint `showcase_slot_unique_card` answered in
advance: letting Postgres raise it would be a `500` where the contract promises
a `422`. The rule exists because the best showcase under the score of 7.2 would
otherwise be nine copies of your best legendary.

`title` is **nullable and optional**, and both mean "no title". This is a
replacement, so an absent title describes a showcase without one — unlike
`PATCH /me`, where absent means "leave it alone". A required `title` would
answer `422` to `{"slots":[]}`, which is exactly what the editor's "clear
everything" button sends.

`DELETE /me/showcase/{position}` empties one slot: `204` with **no body**, so
the client refetches the profile — that is the decision, written here so C is
not guessing. `404` when that position was already empty, `422` outside `1..9`
or for a non-number, and the position is always scoped by the token's user id,
so it can only ever address the caller's own showcase. **Deleting a slot is not
deleting a card**: the `collection` row stays, the player still owns the
hamster.

The 3x3 editor must not call `DELETE` nine times to save a rearrangement:
`PUT` is the atomic save, `DELETE` is for removing one card.

### The public profile, and the leak it would be

`GET /users/{pseudo}` is the **only public route with a path parameter**, and
the reason the OpenAPI security scheme is attached route by route instead of
globally. It answers with no `Authorization` header at all — which is also what
makes it demonstrable from a browser during the presentation.

**It starts from the `user` table, which holds `email` and `password_hash`.**
One `select *`, one `return user`, even a partial spread, and every player's
email becomes scrapable by anyone who knows a pseudo; an exposed argon2 hash is
worse. Three layers, all three deliberate:

1. the `SELECT` names three columns — `id`, `pseudo`, `created_at`
2. the response is built field by field, never from the row
3. a test asserts the **raw serialised body** contains none of `email`,
   `password`, `password_hash`, `pack_credit`, `last_accrual_at`, nor the
   player's uuid — on the text, not on parsed keys, so a nested field is caught
   too

The lookup **lowercases the pseudo**, so `/users/Gauthier` and
`/users/gauthier` are the same player; without it a profile link typed with a
capital 404s on an account that exists. The parameter is validated by the same
`PseudoSchema` as registration, so a `404` always means "no such player" and
never "that pseudo could never have been stored" — those are `422`s.

A player with no showcase gets `slots: []`, `score: 0`, `title: null` — not a
`404`, not a `500`. And `completion_percent` and the showcase come from
`getCompletion` and `loadShowcase`, the same functions `GET /me` and
`PUT /me/showcase` use, so the public page cannot disagree with the owner's own
view. Two tests pin that down: equality with `GET /me`'s percentage, and
object equality with what `PUT /me/showcase` returned.

### The showcase score

`computeShowcaseScore` (`src/showcase/score.ts`) is a pure function and the
**only** place the weights `common 1 / rare 3 / ultra-rare 10 / legendary 30`
appear in `src/` — a test walks the tree to assert that. It will be consumed by
`PUT /me/showcase` (7.1) and `GET /users/{pseudo}` (7.3) and displayed on both
the profile and the public page, so a second copy in a SQL expression would end
up showing two different scores for the same showcase.

Maximum **270**: nine legendaries. The score is summed over the slots that are
*actually filled*, not over nine values some of which would be `null` — an
empty slot does not score 0 by a typing accident, it simply is not in the sum.

`ultra-rare` carries a **hyphen**, as in the PostgreSQL enum and in the
contract. An `ultraRare` key would make the lookup return `undefined` and put a
`NaN` in the response, which serialises as `null` and crashes a non-nullable
Kotlin field far from the mistake — so an unknown rarity throws instead.

### Completion

`getCompletion` (`src/catalogue/completion.ts`) is the single implementation,
shared by `GET /me` and — when 7.3 lands — `GET /users/{pseudo}`, which keeps
only `percent` from it. Two copies would eventually disagree, and the player
would read one percentage on their profile and another on their public page.

**One query**, a `LEFT JOIN` grouped by rarity, with the user id inside the join
condition rather than in a `WHERE` — a `WHERE` would drop every card the player
does *not* own, and with it the totals the query exists to compute. A test
counts the statements through a logged Kysely, so "one query" is asserted rather
than claimed.

Four things that are each a visible bug if done the obvious way:

| rule | what the obvious version does |
|---|---|
| `COUNT(DISTINCT collection.hamster_id)` | `SUM(amount)` yields *"138 % completion"* for a player with duplicates |
| the totals are read from the table | hard-coding 140/84/42/14 gives a wrong percentage from the first card deletion |
| the four keys always present, zeroed | a `GROUP BY` over owned cards alone returns `{}` for a new account, and C's non-nullable Kotlin fields fail |
| `Math.round(x * 10) / 10` | `toFixed(1)` returns a **string** and breaks the schema's `number` |

`total` counts only cards that **have** a rarity. A rarity-less card cannot be
drawn by the weighted engine, so counting it would put part of the catalogue
permanently out of reach and make 100 % unattainable — and it keeps the
invariant the contract promises, that the four tier totals add up to `total`.
Today all 280 cards have one.

Today's figures: `total` **280**, tiers **140 / 84 / 42 / 14** — the 50/30/15/5 %
split of issue 1.2, written by `build_dataset.py`. The ticket text says 288 and
145/86/43/14; 288 is the number of Instagram posts, 8 of which were rejected by
hand.

### The inventory, and the two meanings of "total"

`GET /me/collection` lists the cards the player owns, with `amount` and
`first_obtained_at`. The user id comes from the **verified token and from
nowhere else** — a `?user_id=` parameter here would hand every player's
collection to anyone who can guess a UUID.

```
total_owned   COUNT of distinct cards owned   — never SUM(amount)
total_cards   COUNT(*) FROM hamsters          — read from the table, not 280 in the source
```

`SUM(amount)` is the trap: the two diverge from the very first duplicate, and
swapping them makes the app display *"610 / 280"*.

**`total_owned` does not follow the filters, and `GET /hamsters`'s `total`
does.** That looks inconsistent and is deliberate:

| field | follows the filter? | because |
|---|---|---|
| `GET /hamsters` → `total` | **yes** | it drives the pagination; an unfiltered count makes the infinite scroll ask for pages that do not exist |
| `GET /me/collection` → `total_owned` | **no** | it is half of a progress pair, *"4 of 280"*, next to an unfiltered `total_cards`; the filtered count is `items.length` |

The collection is **not paginated**: it is bounded by the catalogue, 280 rows at
worst, unlike the open-ended `/hamsters`. The client still reads `total_owned`
rather than counting `items`, so adding pagination later costs it nothing.

`sort=rarity` orders **ascending**, and that is not a typo. The PostgreSQL enum
is declared `('legendary','ultra-rare','rare','common')` and an enum sorts by
declaration order, so `ASC` puts the legendary first; `DESC` would open the
screen on the commons. Verified against the live database. `sort=obtained` is
newest first — after a draw, the player wants to see what they just got — and
every sort ends on `hamsters.id`, because card names are not unique and ties
would otherwise drift between two identical requests.

`GET /hamsters/{id}` reuses the same mapper and the same tag aggregation as the
list, and a test asserts strict JSON equality between the two. Building
`image_url` differently in the two endpoints means the detail page shows a
different image from the grid — the kind of discrepancy you only notice at the
defence. A malformed id is a `422` from the schema, never a `500` from Postgres
refusing the cast.

### Opening a booster — one transaction, one lock

`POST /me/packs/open` is the most critical endpoint of the backend, and all of
it lives in `openPack` (`src/packs/open-pack.ts`) inside a **single**
`db.transaction()`. Five effects that stand or fall together:

1. `SELECT pack_credit, last_accrual_at ... FOR UPDATE` — the row lock
2. `accrue(...)`, then `409 NO_PACK_AVAILABLE` if the balance is under 1
3. `UPDATE "user"` with the decremented stock **and** the advanced anchor
4. five draws, then one upsert per card into `collection`
5. one `pack_opening` row and five `pack_opening_card` rows

**Without `forUpdate()` a double-tap opens two boosters on one credit.** Two
transactions read `pack_credit = 1` in parallel, both write `0`, and the player
gets ten cards. Under `READ COMMITTED` — PostgreSQL's default — there is *no*
serialisation error: both requests simply succeed, and nothing in the logs says
otherwise. The lock makes the second one wait for the first's `COMMIT`, re-read
`0`, and answer `409`. A conditional `UPDATE ... WHERE pack_credit > 0` is not a
substitute: it protects the decrement but not the read-modify-write of
`last_accrual_at`.

`was_new` comes from the upsert's `RETURNING amount`, never from a prior "do I
own this?" `SELECT` — with the same card drawn twice in one booster, that
`SELECT` answers "new" both times. `first_obtained_at` is absent from the
`DO UPDATE`, so a duplicate never resets the date the card was first obtained.

`next_pack_in_seconds` is recomputed **after** the decrement: at the cap the
timer is frozen at 0, and a balance dropping from 10 to 9 restarts it.

Only the five cards' descriptions are loaded *outside* the transaction. The lock
serialises that one player's openings, so nothing that merely shapes the
response belongs under it.

#### The two tests worth showing (5.5)

Both bugs this epic can produce are invisible to manual testing, so they have
dedicated suites:

```bash
npx vitest run tests/draw.test.ts            # 100 000 boosters, no database
npx vitest run tests/packs-concurrency.test.ts   # needs the real Postgres
```

`tests/draw.test.ts` tallies 400 000 free cards and 100 000 guaranteed ones from
a **seeded** generator (`tests/prng.ts`): the tolerances are the ticket's, all
beyond 5 sigma at that sample size, so the suite cannot flake — and three runs
give byte-identical counters. A `Math.random()` anywhere in the engine breaks
that one line.

`tests/packs-concurrency.test.ts` fires two openings at the same account with
one credit, 20 times, and expects `1 success / 1 409 / credit 0 / 1 opening / 5
cards` every time. Delete the `.forUpdate()` and all 20 iterations report
`success=2 ... openings=2 cards=10` with no database error whatsoever — which is
what makes the lock worth a slide.

#### Reading a player's draws back (5.4)

The history is there to be evidence — "the player swears they got three
legendaries in a row". The query, straight into psql:

```sql
SELECT o.opened_at, h.name, h.rarity, c.was_new
  FROM pack_opening o
  JOIN pack_opening_card c ON c.pack_opening_id = o.id
  JOIN hamsters h          ON h.id = c.hamster_id
  JOIN "user" u            ON u.id = o.user_id
 WHERE u.pseudo = 'gauthier'          -- stored lowercase, so lowercase it here
 ORDER BY o.opened_at DESC
 LIMIT 25;                            -- 5 rows per opening: 25 = the last 5 packs
```

`pack_opening_card` has **no primary key**, deliberately: the same card can be
drawn twice in one booster, so `(pack_opening_id, hamster_id)` is not unique.
Adding the "cleaner looking" key there makes pack opening fail at random.

### Editing and deleting an account

`PATCH /me` writes a **strict allowlist of five fields** — `pseudo`, `email`,
`showcase_title`, `current_password`, `new_password` — built key by key in the
handler. Anything else in the body is dropped, so `{"pack_credit": 99}` does
nothing; sent on its own it is stripped to an empty body and comes back
`422`. That is mass assignment, and the allowlist is the defence, not zod alone.

- `showcase_title: null` **clears** the title; leaving the key out leaves it
  alone. `null` and absent are different requests.
- `new_password` requires `current_password` (`422` without it, `401` if it is
  wrong). Nothing is written when the check fails.
- Sending back **your own** unchanged email or pseudo returns `200`, not `409`.
  There is no pre-check `select`: Postgres compares a row against the others and
  not against itself, so the conflict simply does not arise. `409` means
  somebody else holds it.
- A body of nothing but `current_password` has nothing to write, so it answers
  the current profile unchanged.

`DELETE /me` re-asks for the password (`401` if wrong, and the account stays),
then deletes the row and answers `204` with an empty body. `collection`,
`showcase_slot` and `pack_opening` are `ON DELETE CASCADE` from `"user"`, and
`pack_opening_card` cascades from `pack_opening` — a second hop.

**A JWT cannot be revoked.** After `DELETE /me` the token stays validly signed
for the rest of its 30 days; what stops it is that the row is gone, so every
later call answers `401 INVALID_CREDENTIALS` — never a 500, and never a 404.
That is the same case B's launch check (issue 4.8) relies on to decide a stored
token is dead.

### The demo account (8.1)

`npm run seed:demo` writes a pre-played account — `demo@hamstermind.local` /
`hamstermind-demo` — straight into the database. A grader who registers a fresh
account sees 0 % and an empty showcase, which is none of the work.

It writes SQL rather than calling `POST /me/packs/open` 45 times: that endpoint
is rate-limited by design, one credit per `PACK_INTERVAL_MS` capped at 5, so
filling a collection through it would take hours and depend on the timer. The
draw rules are not what this script demonstrates.

**Idempotent and deterministic are two separate promises here, and both matter.**

- Idempotent: the account is found by email and reused, and its collection,
  showcase and pack history are purged before being rewritten, all in one
  transaction. `collection` is keyed on `(user_id, hamster_id)` and
  `showcase_slot` on `(user_id, position)`, so an insert without that purge
  fails on the second run. The stored argon2 hash is kept when it still
  verifies, instead of being recomputed — argon2 salts, so re-hashing would
  change the row for nothing.
- Deterministic: which cards are owned, how many copies of each and what sits
  in the showcase all come from one fixed seed, never `ORDER BY random()`.
  `first_obtained_at` is written explicitly rather than defaulting to `now()`.
  Two consecutive runs leave a **byte-identical** account, which is what keeps
  the 8.3 screenshots matching the screen on the day. Card ids are
  `uuid5(shortcode)`, so a `db-reset.sh` reproduces the same pools and the same
  account.

The one field that moves on purpose is `last_accrual_at`, set to now, so the
countdown starts when the seed runs.

It targets **224 of 280 cards = 80.0 %**, deliberately uneven — legendary 6/14,
ultra-rare 28/42, rare 70/84, common 120/140 — because a demo account at 100 %
legendary has nothing left to show on the completion screen. 610 copies in all,
32 cards at 5 or more: that 610 is exactly the figure a `SUM(amount)` regression
in `total_owned` would display as "610 / 280", so the demo account doubles as a
live check on it. The showcase scores 163 of 270.

The script **re-reads its own result through `getCompletion`** and fails loudly
if the account it just wrote is outside 78–82 %, has every legendary, or shows
no duplicate badge. A demo account that is silently wrong is worse than a
script that refuses to finish.

Issue 8.1 says 288 cards and "legendary 8/14". Those are pre-EPIC-1 figures —
288 is the number of Instagram **posts**, before 8 were rejected and before one
card per post. The real catalogue is 280 / 140-84-42-14.

## The contract

`GET /openapi.json` serves the OpenAPI 3.1 document, `GET /docs` the Swagger UI
to read it in. **12 operations over 10 paths** — `/me` carries `GET`, `PATCH`
and `DELETE`.

| Auth | Method | Path | operationId |
|---|---|---|---|
| public | `POST` | `/auth/register` | `registerUser` |
| public | `POST` | `/auth/login` | `loginUser` |
| bearer | `GET` | `/me` | `getMe` |
| bearer | `PATCH` | `/me` | `updateMe` |
| bearer | `DELETE` | `/me` | `deleteMe` |
| bearer | `GET` | `/hamsters` | `listHamsters` |
| bearer | `GET` | `/hamsters/{id}` | `getHamster` |
| bearer | `GET` | `/me/collection` | `getCollection` |
| bearer | `POST` | `/me/packs/open` | `openPack` |
| bearer | `PUT` | `/me/showcase` | `replaceShowcase` |
| bearer | `DELETE` | `/me/showcase/{position}` | `clearShowcaseSlot` |
| public | `GET` | `/users/{pseudo}` | `getPublicProfile` |

Use the `operationId` when talking about an endpoint — it is the shared name.
The **Auth** column is enforced by the middleware, not just documentation: the
10 `bearer` rows answer 401 without a valid token.

Settled, and not to be changed without telling the other two:

- **JSON fields are `snake_case`** (`pack_credit`, `next_pack_in_seconds`,
  `image_url`, `was_new`, `total_owned`). Changing this after the Android data
  classes are written means redoing that work.
- **All dates are ISO 8601 UTC**: `2026-11-26T08:00:00Z`.
- `GET /me` carries the **full** `completion`, with all four rarities, not just a
  percentage.
- `PUT /me/showcase` **replaces the whole showcase**. A position absent from the
  array becomes empty. `DELETE /me/showcase/{position}` empties one slot; the
  card stays in the collection.
- `page_size` on `/hamsters` is capped at **100**, visible in the spec, so a
  client cannot ask for all 280 cards at once.
- `POST /me/packs/open` takes **no request body**.
- Out of scope and deliberately absent: currency, trading, duelling.

Implementation status — the spec was written before the behaviour (issue 3.4 is
the contract), and the handlers land one ticket at a time:

| Endpoint | State |
|---|---|
| `POST /auth/register` | **implemented** (4.1), hits Postgres |
| `POST /auth/login` | **implemented** (4.2), hits Postgres |
| `GET /me` | **implemented** (4.3), hits Postgres |
| `PATCH /me` | **implemented** (4.9), hits Postgres |
| `DELETE /me` | **implemented** (4.9), hits Postgres |
| `POST /me/packs/open` | **implemented** (5.3), hits Postgres |
| `GET /hamsters` | **implemented** (6.1), hits Postgres |
| `GET /hamsters/{id}` | **implemented** (6.2), hits Postgres |
| `GET /me/collection` | **implemented** (6.3), hits Postgres |
| `PUT /me/showcase` | **implemented** (7.1), hits Postgres |
| `DELETE /me/showcase/{position}` | **implemented** (7.8), hits Postgres |
| `GET /users/{pseudo}` | **implemented** (7.3), hits Postgres |

**All 12 endpoints of the frozen contract now answer from Postgres.** `MOCK=1`
is no longer the only way to see the API work — it stays for offline Android
work and for the fixtures' deliberately awkward data.

EPIC-4 is complete, which also closes the brief's **"Data CRUD"** requirement on
`"user"`: Create (`register`), Read (`GET /me`), Update (`PATCH /me`), Delete
(`DELETE /me`). `showcase_slot` carries the same four: Create and Update through
`PUT /me/showcase`, Read through `GET /users/{pseudo}`, Delete through
`DELETE /me/showcase/{position}`.

`src/handlers/index.ts` is the list: a route named there is mounted with a real
handler, anything else is registered in the document alone. `MOCK=1` serves all
12 from fixtures regardless, which is what unblocks Android (see below).

### Review sign-off

The spec costs two other people work once it changes, so it gets walked through
together in `/docs` before anyone codes against it.

| Member | Role | Agreed on | Date |
|---|---|---|---|
| | A — backend | ☐ | |
| | B — Android, auth + packs | ☐ | |
| | C — Android, inventory + profile | ☐ | |

Points to confirm out loud, one by one: the `snake_case` field names, the full
`completion` on `GET /me`, the replace-everything semantics of
`PUT /me/showcase`, and the error codes with their statuses.

## Mock mode — start here if you are on Android

```bash
cd api && MOCK=1 npm run dev
```

**No database needed.** Postgres is never queried in mock mode, so you can work
on a machine where `docker compose up` was never run. From the emulator the base
URL is **`http://10.0.2.2:3000`**, never `localhost:3000` — `localhost` on the
emulator is the emulator itself.

Chosen over Prism and msw: Prism means a second process and a second dependency
for stateless responses, msw lives in the browser and is no use on Android.
Hono handlers returning fixtures give one process, one URL, the same zod schemas
validating the mock's own responses, and a gradual switchover — each endpoint
moves from fixture to real handler without you changing anything.

**Every mock response is validated against the route's own schema before it is
sent.** A mock drifted from the spec is worse than no mock, so it fails loudly
on the server instead of quietly lying to you.

### Triggers

Nothing is random. Every case you need to build a screen for is reachable on
demand:

| Call | Result |
|---|---|
| `POST /auth/login`, password `password` | 200 + a really signed JWT |
| `POST /auth/login`, any other password | 401 `INVALID_CREDENTIALS` |
| `POST /auth/register`, `email: "taken@example.com"` | 409 `EMAIL_TAKEN` |
| `POST /auth/register`, `pseudo: "taken"` | 409 `PSEUDO_TAKEN` |
| `POST /me/packs/open` | 200 four times, then 409 `NO_PACK_AVAILABLE` |
| `PUT /me/showcase`, same position twice | 422 `DUPLICATE_POSITION` |
| `PUT /me/showcase`, same card twice | 422 `DUPLICATE_CARD` |
| `PUT /me/showcase`, an unowned card | 422 `CARD_NOT_OWNED` |
| `DELETE /me/showcase/{position}` on an empty slot | 404 `NOT_FOUND` |
| `GET /users/nobody` | 404 `NOT_FOUND` |
| `GET /hamsters?page_size=1000` | 422 `VALIDATION_ERROR` |
| `PATCH /me` or `DELETE /me`, wrong password | 401 `INVALID_CREDENTIALS` |

The pack counter lives in memory for the life of the process: restart the server
to get your four openings back.

**The token is really signed** with `JWT_SECRET`, not a dummy string, so you can
exercise your interceptor and your token storage with no special case. It goes
through the same `signToken` as the real API, so the mock cannot drift from the
middleware that validates it.

**The mock sits behind that middleware.** The 10 protected endpoints answer 401
in mock mode too, so the flow is the real one: register or log in, store the
token, send it on everything else. `GET /me` with no header is a 401, not a
fixture.

### The fixtures are deliberately awkward

10 cards covering all four rarities, a collection with a card owned 7 times, a
showcase with 4 of the 9 slots filled. And on purpose: one description of over
400 characters, one name of 60 characters, accented characters, one `likes:
null`, one card with no tags. A tidy fixture hides the text overflow until the
week of the demo.

`image_url` points at `picsum.photos`, not Instagram: the real CDN URLs are
signed and the ones in the repository have already expired, and you need images
that actually load to test Coil.

## Error format — frozen, read this before writing client code

**Every** error from this API, at every status, has exactly this body:

```json
{ "code": "NO_PACK_AVAILABLE", "message": "No booster credit available yet." }
```

Two keys. No `details`, no `issues` array, no stack trace, ever. Validation
failures, business errors, unknown routes and 500s all come out this way, so the
Android mapping is written once.

| Code | Status | When |
|---|---|---|
| `EMAIL_TAKEN` | 409 | registering with a known email |
| `PSEUDO_TAKEN` | 409 | registering or renaming to a taken pseudo |
| `NO_PACK_AVAILABLE` | 409 | opening a pack with no credit |
| `INVALID_CREDENTIALS` | 401 | wrong password **or** unknown email |
| `VALIDATION_ERROR` | 422 | the request failed schema validation |
| `CARD_NOT_OWNED` | 422 | showcasing a card you do not own |
| `DUPLICATE_POSITION` | 422 | two slots on the same position |
| `DUPLICATE_CARD` | 422 | the same card on two positions |
| `NOT_FOUND` | 404 | unknown pseudo, unknown id, unknown route |
| `INTERNAL_ERROR` | 500 | never thrown on purpose |

`INVALID_CREDENTIALS` returns the **same message** for a wrong password and an
unknown email. A different message would tell an attacker which accounts exist.

`INTERNAL_ERROR` is in the list because an exhaustive `when` on the Kotlin side
needs a branch for it, and because the 500 handler answers in this same shape.
The exception's own message is never forwarded: a Postgres error carries the SQL
and sometimes the values.

Adding a code is a contract change: agree it with the other two first, then
`src/errors.ts`. The list is a frozen union, so an unknown code does not compile.

## Shared schemas

One definition per entity, reused by every endpoint through `$ref` in the
OpenAPI document rather than copied inline.

| Module | Exports |
|---|---|
| `src/schemas/identity.ts` | `PseudoSchema`, `EmailSchema`, `normalisePseudo`, `normaliseEmail` |
| `src/schemas/hamster.ts` | `RaritySchema`, `HamsterSchema` |
| `src/schemas/user.ts` | `PublicUserSchema`, `CompletionSchema`, `AuthResponseSchema` |
| `src/schemas/showcase.ts` | `ShowcaseSlotInputSchema`, `ShowcaseSlotSchema`, `ShowcaseSchema` |

Column renames to know: `hamsters.url` → `image_url`, `hamsters.source` →
`source_url`. The CDN URL **is** exposed — we store no copy of the images, the
app loads them from Instagram directly, and a 403 on one means the dataset needs
refreshing, not that the app is broken.

`HamsterSchema.likes` is nullable and `CompletionSchema.by_rarity` always carries
all four rarities, even at zero.

## Directory layout

Settled in issue 3.1 so that each new file does not reopen the discussion.

```
api/
  src/
    index.ts            server bootstrap + route mounting
    env.ts              environment variable validation      (3.2)
    db.ts               Kysely instance + pg pool            (3.2)
    db-types.ts         GENERATED by kysely-codegen — do not edit
    schemas/            shared zod schemas                   (3.3)
      identity.ts       pseudo/email rules + normalisation   (4.1)
    errors.ts           error codes + normalised helper      (3.3)
    auth/token.ts       signToken / verifyToken              (3.6)
    auth/password.ts    argon2id hash / verify               (4.1)
    middleware/auth.ts  JWT verification + public allowlist  (3.6)
    routes/             OpenAPI DEFINITIONS only, no logic
      auth.ts  me.ts  hamsters.ts  collection.ts
      packs.ts  showcase.ts  users.ts
    handlers/           the real implementations, by epic    (4.1+)
      index.ts          which routes are mounted vs declared
      auth.ts           register + login                     (4.1, 4.2)
      me.ts             GET/PATCH/DELETE /me + completion    (4.3, 4.9)
      packs.ts          POST /me/packs/open                  (5.3)
      hamsters.ts       GET /hamsters, GET /hamsters/{id}     (6.1, 6.2)
      collection.ts     GET /me/collection                   (6.3)
      showcase.ts       PUT + DELETE /me/showcase            (7.1, 7.8)
      users.ts          GET /users/{pseudo}, public          (7.3)
    db-errors.ts        23505 -> EMAIL_TAKEN / PSEUDO_TAKEN    (4.1)
    packs/
      accrual.ts        accrue: credits + the new anchor     (5.2)
      draw.ts           weight tables, PURE, no DB           (5.1)
      cards.ts          rarity -> a real card, takes a trx   (5.1)
      open-pack.ts      THE transaction + the row lock       (5.3)
    catalogue/
      hamsters.ts       row -> Hamster, list + filters       (5.3, 6.1, 6.2)
      collection.ts     the inventory query + its totals     (6.3)
      completion.ts     getCompletion, one query, shared     (6.4)
    showcase/
      score.ts          weights 1/3/10/30, PURE, no DB       (7.2)
      replace.ts        the transaction + loadShowcase       (7.1, 7.8)
      profile.ts        the public profile allow-list        (7.3)
    mock/               fixtures + mock handlers             (3.5)
  scripts/
    seed-demo.ts        the pre-played demo account          (8.1)
  tests/
  Dockerfile            multi-stage, node:22                 (3.7)
  .dockerignore
```

## Two constraints to know

**zod 4, not 3.** `@hono/zod-openapi@1.x` declares `zod: ^4.0.0` as a peer
dependency. Installing zod 3 produces obscure typing errors inside
`createRoute()` definitions that look like Hono bugs. Keep zod on `^4`.

**ESM + NodeNext means relative imports carry the `.js` extension**, even though
the file on disk is `.ts`:

```ts
import { env } from './env.js';   // correct
import { env } from './env';      // TS2835 at compile time
```

This is normal for `"type": "module"` with `moduleResolution: NodeNext`; the
extension refers to the emitted output.

**`types: ["node"]` is not optional** in `tsconfig.json`. TypeScript 7 does not
pull `@types/*` in automatically the way 5.x did: without that line, `process`
and `console` fail to resolve with a misleading
*"Do you need to install type definitions for node?"* even though `@types/node`
is installed. If a global from another `@types` package goes missing, add it to
that array.
