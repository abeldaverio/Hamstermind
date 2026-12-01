#!/usr/bin/env bash
#
# Rebuild the local database from scratch: destroy the volume, replay
# database/scripts/, wait for the load to actually finish, then verify it.
#
# This exists because "start over from scratch" is the most frequent operation
# of this project. The scripts in docker-entrypoint-initdb.d only ever run on a
# virgin volume, so every change to 00_schemas.sql, to 01_fill.sql or to a CSV
# in database/data/ requires the full sequence — and the sequence is only
# correct if you remember the `-v`.
#
# Usage:
#   ./scripts/db-reset.sh          interactive, asks for confirmation
#   ./scripts/db-reset.sh --yes    no confirmation, for scripted use
#
# Exit codes: 0 on success, non-zero on any failure or refusal to proceed.

set -Eeuo pipefail

# Run from the repository root whatever directory the caller is in: every path
# in docker-compose.yaml is relative to it.
ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

ENV_FILE="database/.env"
EXAMPLE_FILE="database/.env.example"

# How many cards 01_fill.sql is expected to load. 280: issue 1.1 rebuilt
# the dataset at one card per Instagram post (it was 450 when a carousel
# contributed one card per image) and 8 were then rejected by hand. It may drift
# slightly below 280 as the artist
# deletes posts. A mismatch is a warning, not a failure — zero rows is the
# failure.
EXPECTED_CARDS="${EXPECTED_CARDS:-280}"

# The 8 tables of schema v2.
EXPECTED_TABLES=(
  user hamsters collection tag hamster_tag
  pack_opening pack_opening_card showcase_slot
)

READY_TIMEOUT="${READY_TIMEOUT:-120}"

ASSUME_YES=0

bold=$'\033[1m'; red=$'\033[31m'; green=$'\033[32m'; yellow=$'\033[33m'; off=$'\033[0m'
if [[ ! -t 1 ]]; then bold=''; red=''; green=''; yellow=''; off=''; fi

die() { printf '%s\n' "${red}error:${off} $*" >&2; exit 1; }
info() { printf '%s\n' "$*"; }
warn() { printf '%s\n' "${yellow}warning:${off} $*" >&2; }

for arg in "$@"; do
  case "$arg" in
    -y|--yes) ASSUME_YES=1 ;;
    -h|--help) awk 'NR>1 && /^#/ {sub(/^# ?/, ""); print; next} NR>1 {exit}' "${BASH_SOURCE[0]}"; exit 0 ;;
    *) die "unknown argument: $arg (try --help)" ;;
  esac
done

command -v docker >/dev/null 2>&1 || die "docker is not on PATH"

# ── the environment file ────────────────────────────────────────────────────
#
# Checked before anything is destroyed: without it `docker compose up` starts a
# postgres with no POSTGRES_USER and the failure says nothing about this file.
if [[ ! -f "$ENV_FILE" ]]; then
  die "$ENV_FILE is missing.

  Copy the example and try again:

      cp $EXAMPLE_FILE $ENV_FILE

  Nothing has been changed."
fi

read_var() {
  local value
  value="$(grep -E "^[[:space:]]*$1=" "$ENV_FILE" | tail -n 1 | cut -d= -f2- || true)"
  printf '%s' "${value%$'\r'}"
}

PGUSER="$(read_var POSTGRES_USER)"
PGDB="$(read_var POSTGRES_DB)"
[[ -n "$PGUSER" ]] || die "POSTGRES_USER is not set in $ENV_FILE"
[[ -n "$PGDB" ]] || die "POSTGRES_DB is not set in $ENV_FILE"

# ── confirmation ────────────────────────────────────────────────────────────
#
# Not decoration. The manual card tagging of issue 1.6 lives only in this
# volume, and this script is what destroys it.
if [[ "$ASSUME_YES" -ne 1 ]]; then
  cat <<WARNING

  ${bold}${red}DESTRUCTIVE: all local data will be lost, including any tagging
  not yet exported.${off}

  This deletes the ${bold}hamstermind_pgdata${off} volume and rebuilds the database from
  database/scripts/ and database/data/. Accounts, collections, showcases and
  card tags all go with it.

WARNING
  if [[ ! -t 0 ]]; then
    die "no terminal to ask for confirmation. Re-run with --yes if that is what you want."
  fi
  # `|| reply=''` so an EOF on stdin aborts with the message rather than dying
  # silently on `set -e`.
  read -r -p "  Type 'yes' to continue: " reply || reply=''
  if [[ "$reply" != "yes" ]]; then
    printf '\n  %s\n' "Aborted. Nothing was deleted."
    exit 1
  fi
  echo
fi

# ── rebuild ─────────────────────────────────────────────────────────────────
#
# Everything goes through `docker compose`: the db service declares
# `restart: always`, so a plain `docker stop` would bring the container
# straight back.
info "${bold}1/4${off} removing the containers and the volume"
docker compose down -v

info "${bold}2/4${off} starting postgres"
docker compose up -d db

# ── wait for the load to finish ─────────────────────────────────────────────
#
# `pg_isready` is not enough on its own: the postgres entrypoint runs a
# temporary internal server to execute docker-entrypoint-initdb.d, and that
# server answers while 00_schemas.sql and the COPY are still running.
#
# Nor is "the query succeeded" enough, which is what this used to wait for:
# 00_schemas.sql creates "hamsters" and 01_fill.sql fills it as a separate
# script, so there is a window where the table exists and is still empty. The
# query then returns 0 *successfully*, the loop breaks, and the script aborts
# with "01_fill.sql loaded 0 cards" on a reseed that was about to succeed —
# observed once in five runs, with `COPY 288` in the logs right afterwards.
#
# So the real condition is a count that is both readable and non-zero. A
# genuinely empty seed now fails on the timeout below rather than instantly,
# which is the right trade: a false pass would be far worse than a slow failure.
info "${bold}3/4${off} waiting for the schema and the seed (up to ${READY_TIMEOUT}s)"

psql_q() {
  docker compose exec -T db psql -U "$PGUSER" -d "$PGDB" -tAc "$1" 2>/dev/null
}

count=''
deadline=$(( SECONDS + READY_TIMEOUT ))
while (( SECONDS < deadline )); do
  if count="$(psql_q 'SELECT count(*) FROM "hamsters";')" \
     && [[ "$count" =~ ^[0-9]+$ ]] && (( count > 0 )); then
    break
  fi
  count=''
  sleep 1
  printf '.'
done
printf '\n'

if [[ -z "$count" ]]; then
  docker compose logs --tail 40 db >&2
  die "the database never reported a non-empty \"hamsters\" table within ${READY_TIMEOUT}s.
  Either initialisation did not finish, or 01_fill.sql loaded 0 cards. Logs above.
  If it loaded 0: check that database/data/hamsters.csv exists and that its header
  matches the column list in database/scripts/01_fill.sql."
fi

# ── verify ──────────────────────────────────────────────────────────────────
info "${bold}4/4${off} verifying"

if [[ "$count" -eq 0 ]]; then
  docker compose logs --tail 40 db >&2
  die "the schema is up but 01_fill.sql loaded 0 cards. Logs above.
  Check that database/data/hamsters.csv exists and that its header matches the
  column list in database/scripts/01_fill.sql."
fi

missing=()
for table in "${EXPECTED_TABLES[@]}"; do
  present="$(psql_q "SELECT to_regclass('public.\"$table\"') IS NOT NULL;")"
  [[ "$present" == "t" ]] || missing+=("$table")
done

if (( ${#missing[@]} > 0 )); then
  die "${#missing[@]} of the ${#EXPECTED_TABLES[@]} v2 tables are missing: ${missing[*]}
  00_schemas.sql did not run to completion — check the logs with
  \`docker compose logs db\`."
fi

distribution="$(psql_q "
  SELECT string_agg(c::text, '/' ORDER BY ord)
  FROM (
    SELECT count(*) AS c,
           array_position(ARRAY['common','rare','ultra-rare','legendary']::text[], rarity::text) AS ord
    FROM \"hamsters\" GROUP BY rarity
  ) s;
")"

if [[ "$count" -ne "$EXPECTED_CARDS" ]]; then
  warn "expected $EXPECTED_CARDS cards, loaded $count.
  Either database/data/hamsters.csv changed, or EXPECTED_CARDS in this script is
  stale — re-export the seed from the app, which updates it."
fi

printf '\n%s\n\n' "${green}OK${off} — ${#EXPECTED_TABLES[@]} tables, ${count} cards (${distribution})"
