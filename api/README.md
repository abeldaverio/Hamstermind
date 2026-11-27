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

Five variables, validated once at startup by `src/env.ts`.

| Variable | Default | Notes |
|---|---|---|
| `DATABASE_URL` | — | `localhost:5432` from your machine, `db:5432` from a container |
| `JWT_SECRET` | — | **32 characters minimum** |
| `PACK_INTERVAL_MS` | `600000` | 10 min in game, `30000` for the demo |
| `PORT` | `3000` | |
| `NODE_ENV` | `development` | `test` stops the server from binding a port |

**The server refuses to start on an invalid environment.** It prints which
variables are wrong and exits 1 — it never listens in a degraded state. Signing
JWTs with an `undefined` secret works fine and only surfaces as "nobody can log
in" much later, far from the cause.

`npm run dev` and `npm start` load `.env` through Node's own
`--env-file-if-exists`, so no dotenv dependency.

## Health endpoints

| Endpoint | Meaning |
|---|---|
| `GET /health` | the API is up. Touches nothing, answers even with Postgres down |
| `GET /health/db` | the pool actually reaches Postgres. 503 if not |

They are split on purpose: one tells you the process is alive, the other tells
you the database is reachable. A single endpoint doing both cannot distinguish
the two failures.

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
  client cannot ask for all 288 cards with their tags at once.
- `POST /me/packs/open` takes **no request body**.
- Out of scope and deliberately absent: currency, trading, duelling.

The routes are declared in the spec but have **no implementation yet** (issue
3.4 is the contract, not the behaviour). Calling one returns `404 NOT_FOUND`
until the mock (3.5) and then the real handlers land.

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
exercise your interceptor and your token storage with no special case — and the
same token will pass the real middleware.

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
    errors.ts           error codes + normalised helper      (3.3)
    middleware/auth.ts  JWT verification                     (3.6)
    routes/
      auth.ts  me.ts  hamsters.ts  collection.ts
      packs.ts  showcase.ts  users.ts
    mock/               fixtures + mock handlers             (3.5)
  tests/
  Dockerfile                                                 (3.7)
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
