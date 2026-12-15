#!/usr/bin/env python3
"""Rebuild the hamster dataset at one card per Instagram post (issue 1.1).

Replaces ``scrapping/main.py`` + ``scrapping/add_rarity.py``. It is **meant to be
re-run**: card ids are ``uuid5(DNS, shortcode)``, so a second run produces exactly
the same ids and never orphans anyone's collection.

Why one card per post
---------------------
The old pipeline inserted one card per *image*, so a carousel contributed several
cards that all shared the post's like count. They landed side by side in the
rarity ranking and inherited the same tier: a single carousel produced 11 of the
22 legendary cards. One card per post removes the skew, and with it the sidecar
iteration, the MD5 dedupe, the aspect-ratio filter and the Pillow dependency.

The image URL needs no network
------------------------------
``url`` is derived from the shortcode:

    https://www.instagram.com/p/<shortcode>/media/?size=l

That endpoint is unsigned and carries no expiry -- Instagram resolves it to the
current CDN image on each request, so it cannot go stale. The previous design
stored the signed CDN URL, which died after ~4 days and had to be re-scraped.

Likes need a login (as of Nov 2026)
-----------------------------------
``post.likes`` comes from Instagram's post-metadata API, which stopped answering
anonymous requests: Instaloader 4.16 raises ``BadResponseException: Fetching Post
metadata failed`` for every shortcode without a session. So ``--with-likes`` is
opt-in and needs ``instaloader --login <account>`` to have been run first. Use a
throwaway account: scraping gets accounts banned.

Without it the script still does everything else, and ``likes`` is left **NULL**
rather than 0 -- ``add_rarity.py``'s ``except`` left failures at 0, which silently
pushed those cards into ``common``.

Usage
-----
    python3 scraping/build_dataset.py --dry-run          # show what would change
    python3 scraping/build_dataset.py                    # apply, no network
    python3 scraping/build_dataset.py --with-likes       # refresh likes & recompute rarity (needs a session)
    python3 scraping/build_dataset.py --recompute-rarity # recompute rarity from existing DB likes
"""

from __future__ import annotations

import argparse
import hashlib
import os
import re
import sys
import time
import uuid
from collections import Counter
from typing import Iterable

import psycopg2
import psycopg2.extras

# The spec's namespace (issue 1.1). Must never change: it is what makes the ids
# reproducible across runs.
NS = uuid.UUID("6ba7b810-9dad-11d1-80b4-00c04fd430c8")

IMAGE_URL = "https://www.instagram.com/p/{shortcode}/media/?size=l"

SHORTCODE_RE = re.compile(r"/p/([A-Za-z0-9_-]+)")

# Rarest first. Used to break ties when a post's old cards disagree on tier.
RARITY_ORDER = ["legendary", "ultra-rare", "rare", "common"]

# Target tier shares (issue 1.2): 5% legendary, 15% ultra-rare, 30% rare, 50% common.
RARITY_SHARES = (
    ("legendary", 0.05),
    ("ultra-rare", 0.15),
    ("rare", 0.30),
)

SLEEP_BETWEEN_POSTS = 2.5


def connect():
    """Connect using DATABASE_URL, else the same defaults as scrapping/init_db.py."""
    url = os.environ.get("DATABASE_URL")
    if url:
        return psycopg2.connect(url)
    return psycopg2.connect(
        dbname=os.environ.get("POSTGRES_DB", "hamstermind_db"),
        user=os.environ.get("POSTGRES_USER", "root"),
        password=os.environ.get("POSTGRES_PASSWORD", "root"),
        host=os.environ.get("POSTGRES_HOST", "localhost"),
        port=os.environ.get("POSTGRES_PORT", "5432"),
    )


def shortcode_of(source: str) -> str | None:
    match = SHORTCODE_RE.search(source or "")
    return match.group(1) if match else None


def pick_rarity(values: Iterable[str | None]) -> str | None:
    """Most common tier among a post's old cards; ties break to the LESS rare one.

    Carousel siblings shared a like count, so they sat adjacent in the ranking and
    could straddle a tier boundary. Breaking ties downwards avoids inventing
    legendaries. This is provisional either way: the honest value comes from
    recomputing percentiles over the 280 cards once `likes` is available (issue 1.2).
    """
    present = [v for v in values if v]
    if not present:
        return None
    counts = Counter(present)
    best = max(counts.values())
    tied = [r for r in RARITY_ORDER if counts.get(r, 0) == best]
    return tied[-1] if tied else None


def build_cards(rows: list[dict]) -> tuple[list[dict], dict[str, int]]:
    """Collapse the per-image rows into one card per post."""
    by_post: dict[str, list[dict]] = {}
    skipped_no_shortcode = 0

    for row in rows:
        shortcode = shortcode_of(row["source"])
        if not shortcode:
            skipped_no_shortcode += 1
            continue
        by_post.setdefault(shortcode, []).append(row)

    cards = []
    disagreeing = 0
    for shortcode, siblings in sorted(by_post.items()):
        rarities = {s["rarity"] for s in siblings if s["rarity"]}
        if len(rarities) > 1:
            disagreeing += 1

        card_id = str(uuid.uuid5(NS, shortcode))
        # Descriptions are identical across a post's siblings (verified: 0 of 73
        # carousels disagree), so any sibling's text is the post's caption.
        first = siblings[0]
        cards.append(
            {
                "id": card_id,
                "name": f"Hamster IG {card_id[:6]}",
                "description": first["description"],
                "artist": first["artist"],
                "url": IMAGE_URL.format(shortcode=shortcode),
                "source": f"https://www.instagram.com/p/{shortcode}/",
                "rarity": pick_rarity(s["rarity"] for s in siblings),
            }
        )

    stats = {
        "posts": len(by_post),
        "carousels": sum(1 for v in by_post.values() if len(v) > 1),
        "rarity_disagreements": disagreeing,
        "skipped_no_shortcode": skipped_no_shortcode,
    }
    return cards, stats


def fetch_likes(shortcodes: list[str]) -> tuple[dict[str, int], list[str]]:
    """Fetch like counts. Requires a saved Instaloader session; see the module docstring."""
    try:
        import instaloader
    except ImportError:
        sys.exit("error: --with-likes needs instaloader (pip install -r scraping/requirements.txt)")

    loader = instaloader.Instaloader(
        download_videos=False,
        download_video_thumbnails=False,
        save_metadata=False,
        compress_json=False,
        quiet=True,
    )

    username = os.environ.get("INSTAGRAM_USER")
    if username:
        try:
            loader.load_session_from_file(username)
            print(f"  loaded Instaloader session for @{username}")
        except FileNotFoundError:
            sys.exit(
                f"error: no saved session for @{username}.\n"
                f"  Run:  instaloader --login {username}\n"
                "  Use a throwaway account: scraping gets accounts banned."
            )
    else:
        print(
            "  warning: INSTAGRAM_USER is not set, trying anonymously.\n"
            "  Anonymous metadata requests have been refused since ~Nov 2026;\n"
            "  expect every post to fail and `likes` to stay NULL."
        )

    likes: dict[str, int] = {}
    failed: list[str] = []

    for index, shortcode in enumerate(shortcodes, start=1):
        try:
            post = instaloader.Post.from_shortcode(loader.context, shortcode)
            likes[shortcode] = post.likes
            print(f"  [{index}/{len(shortcodes)}] {shortcode}: {post.likes} likes")
        except Exception as exc:  # noqa: BLE001 - a deleted post must not kill the run
            failed.append(shortcode)
            print(f"  [{index}/{len(shortcodes)}] {shortcode}: FAILED ({type(exc).__name__})")
        time.sleep(SLEEP_BETWEEN_POSTS)

    return likes, failed


def apply_changes(conn, cards: list[dict], likes: dict[str, int]) -> dict[str, int]:
    """Upsert the cards and drop everything else, in one transaction."""
    with conn.cursor() as cur:
        psycopg2.extras.execute_batch(
            cur,
            """
            INSERT INTO "hamsters" (id, name, description, artist, url, source, rarity, likes)
            VALUES (%(id)s, %(name)s, %(description)s, %(artist)s, %(url)s, %(source)s,
                    %(rarity)s::rarity, %(likes)s)
            ON CONFLICT (id) DO UPDATE SET
                -- name is NOT overwritten: a manual rename must survive a re-run.
                description = EXCLUDED.description,
                artist      = EXCLUDED.artist,
                url         = EXCLUDED.url,
                source      = EXCLUDED.source,
                rarity      = COALESCE(EXCLUDED.rarity, "hamsters".rarity),
                -- never clobber a known like count with NULL
                likes       = COALESCE(EXCLUDED.likes, "hamsters".likes)
            """,
            [
                {**card, "likes": likes.get(shortcode_of(card["source"]))}
                for card in cards
            ],
            page_size=100,
        )

        keep = tuple(card["id"] for card in cards)
        cur.execute('DELETE FROM "hamsters" WHERE id NOT IN %s', (keep,))
        deleted = cur.rowcount

        cur.execute('SELECT count(*) FROM "hamsters"')
        total = cur.fetchone()[0]

    conn.commit()
    return {"deleted": deleted, "total": total}


def compute_rarities(rows: list[dict], *, allow_hash_fallback: bool = False) -> dict[str, str]:
    """Assign rarity tiers by descending `likes` (5% / 15% / 30% / 50%).

    Cards with `likes is None` sort after all cards with known likes so they
    do not skew the top tiers while keeping `likes` NULL in the database.
    When no card has likes yet, returns `{}` unless `allow_hash_fallback` is
    True, in which case cards are ranked by a deterministic SHA-256 hash of
    their `id` so the 5/15/30/50% split is uniform and reproducible.
    """
    has_likes = any(r.get("likes") is not None for r in rows)
    if not has_likes and not allow_hash_fallback:
        return {}

    ranked = sorted(
        rows,
        key=lambda r: (
            r.get("likes") is not None,
            r.get("likes") or 0,
            hashlib.sha256(r["id"].encode()).hexdigest(),
        ),
        reverse=True,
    )
    total = len(ranked)
    cutoffs: list[tuple[int, str]] = []
    cursor = 0
    for tier, share in RARITY_SHARES:
        cursor += int(total * share)
        cutoffs.append((cursor, tier))

    assignments: dict[str, str] = {}
    for idx, row in enumerate(ranked):
        tier = "common"
        for limit, candidate in cutoffs:
            if idx < limit:
                tier = candidate
                break
        assignments[row["id"]] = tier
    return assignments


def apply_rarities(conn, assignments: dict[str, str]) -> int:
    """Persist computed rarity tiers by card id."""
    if not assignments:
        return 0
    with conn.cursor() as cur:
        psycopg2.extras.execute_batch(
            cur,
            'UPDATE "hamsters" SET rarity = %(rarity)s::rarity WHERE id = %(id)s',
            [{"id": card_id, "rarity": tier} for card_id, tier in assignments.items()],
            page_size=100,
        )
    conn.commit()
    return len(assignments)


def report(conn) -> None:
    """Print the epic's acceptance-criteria checks."""
    with conn.cursor() as cur:
        cur.execute('SELECT count(*) FROM "hamsters"')
        total = cur.fetchone()[0]
        cur.execute('SELECT count(*) FROM "hamsters" WHERE likes IS NULL')
        no_likes = cur.fetchone()[0]
        cur.execute(
            'SELECT count(*) FROM (SELECT source FROM "hamsters"'
            " GROUP BY source HAVING count(*) > 1) d"
        )
        dupes = cur.fetchone()[0]
        cur.execute(
            'SELECT rarity, count(*) FROM "hamsters" GROUP BY rarity ORDER BY 2 DESC'
        )
        distribution = cur.fetchall()

    print("\nacceptance criteria")
    print(f"  cards                      : {total}")
    print(f"  duplicate `source` values  : {dupes}      (must be 0)")
    print(f"  cards without likes        : {no_likes}")
    print("  rarity distribution        : " + ", ".join(f"{r or 'NULL'}={n}" for r, n in distribution))


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--dry-run", action="store_true", help="show what would change, write nothing")
    parser.add_argument(
        "--with-likes",
        action="store_true",
        help="also refresh like counts and recompute rarity (needs a saved Instaloader session; see INSTAGRAM_USER)",
    )
    parser.add_argument(
        "--recompute-rarity",
        action="store_true",
        help="recompute rarity tiers (5/15/30/50%%) from likes already in the database",
    )
    args = parser.parse_args()

    conn = connect()
    with conn.cursor(cursor_factory=psycopg2.extras.RealDictCursor) as cur:
        cur.execute('SELECT id, name, description, artist, url, source, rarity, likes FROM "hamsters"')
        rows = [dict(r) for r in cur.fetchall()]

    existing_likes = {
        str(uuid.uuid5(NS, code)): r["likes"]
        for r in rows
        if (code := shortcode_of(r["source"])) and r.get("likes") is not None
    }

    print(f"read {len(rows)} existing rows")

    cards, stats = build_cards(rows)
    print(
        f"collapsed to {stats['posts']} cards "
        f"({stats['carousels']} carousel posts, {len(rows) - stats['posts']} rows to drop)"
    )
    if stats["skipped_no_shortcode"]:
        print(f"  warning: {stats['skipped_no_shortcode']} rows had no parsable shortcode")
    if stats["rarity_disagreements"]:
        print(
            f"  note: {stats['rarity_disagreements']} posts had siblings on different tiers; "
            "kept the most common (ties break to the less rare)"
        )

    likes: dict[str, int] = {}
    if args.with_likes:
        print("\nfetching like counts")
        codes = [shortcode_of(c["source"]) for c in cards]
        likes, failed = fetch_likes([c for c in codes if c])
        print(f"  got {len(likes)}, failed {len(failed)}")
        if failed:
            print("  failed: " + ", ".join(failed[:20]) + (" ..." if len(failed) > 20 else ""))

    if args.dry_run:
        print("\n--dry-run: nothing written")
        for card in cards[:3]:
            print(f"  {card['id']}  {card['name']}  {card['url']}")
        print(f"  ... {len(cards)} cards total")
        if args.recompute_rarity or likes:
            preview_rows = [
                {
                    "id": card["id"],
                    "likes": likes.get(shortcode_of(card["source"]), existing_likes.get(card["id"])),
                }
                for card in cards
            ]
            assignments = compute_rarities(preview_rows, allow_hash_fallback=args.recompute_rarity)
            if assignments:
                counts = Counter(assignments.values())
                print(
                    "  projected rarity           : "
                    + ", ".join(f"{r}={counts.get(r, 0)}" for r in RARITY_ORDER)
                )
            else:
                print("  projected rarity           : skipped (no likes available)")
        report(conn)
        conn.close()
        return

    result = apply_changes(conn, cards, likes)
    print(f"\nwrote {len(cards)} cards, deleted {result['deleted']} stale rows")

    if args.recompute_rarity or likes:
        with conn.cursor(cursor_factory=psycopg2.extras.RealDictCursor) as cur:
            cur.execute('SELECT id, likes FROM "hamsters"')
            like_rows = [dict(r) for r in cur.fetchall()]
        assignments = compute_rarities(like_rows, allow_hash_fallback=args.recompute_rarity)
        if assignments:
            updated = apply_rarities(conn, assignments)
            print(f"recomputed rarity for {updated} cards")
        else:
            print("skipped rarity recomputation: no cards have likes yet")

    report(conn)
    conn.close()


if __name__ == "__main__":
    main()
