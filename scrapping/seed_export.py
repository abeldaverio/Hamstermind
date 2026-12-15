"""Write the database back out to the seed CSV.

Why this exists
---------------
The database is disposable: ``scripts/db-reset.sh`` drops the volume and reloads
``database/data/hamsters.csv``. So a card deleted in the Streamlit app is gone
from the database but **still in the CSV**, and the next reset brings it back.
Measured: delete a card, run ``build_dataset.py`` -> stays deleted; run
``db-reset.sh`` -> it is back.

The CSV is the real data. Exporting it is what makes a curation permanent, and
committing it is what means no teammate repeats the work.

The export goes through Postgres (``COPY ... TO STDOUT``) rather than string
concatenation, so the multi-line captions stay correctly quoted -- the column
list and order match the ``COPY`` in ``database/scripts/01_fill.sql``.
"""

from __future__ import annotations

import csv
import os
import re
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
CSV_PATH = REPO_ROOT / "database" / "data" / "hamsters.csv"
RESET_SCRIPT = REPO_ROOT / "scripts" / "db-reset.sh"

# Must stay identical to the column list in database/scripts/01_fill.sql.
EXPORT_SQL = (
    'COPY (SELECT id, name, description, artist, url, source, rarity, likes '
    'FROM "hamsters" ORDER BY id) TO STDOUT WITH CSV HEADER'
)


def seed_row_count() -> int | None:
    """How many cards the seed CSV currently holds, or None if unreadable.

    Compared against the live row count, this is what tells you whether your
    deletions have been exported yet.
    """
    try:
        with open(CSV_PATH, newline="") as handle:
            return sum(1 for _ in csv.DictReader(handle))
    except (OSError, csv.Error):
        return None


def _update_expected_cards(count: int) -> bool:
    """Point db-reset.sh's EXPECTED_CARDS at the new count.

    Without this, every reset prints a warning about the old number. Returns
    True if the file was changed.
    """
    try:
        text = RESET_SCRIPT.read_text()
    except OSError:
        return False

    pattern = re.compile(r'^(EXPECTED_CARDS="\$\{EXPECTED_CARDS:-)(\d+)(\}")', re.MULTILINE)
    match = pattern.search(text)
    if not match or match.group(2) == str(count):
        return False

    RESET_SCRIPT.write_text(pattern.sub(rf"\g<1>{count}\g<3>", text, count=1))
    return True


def export_seed(cursor) -> dict:
    """Write the live table to the seed CSV. Returns a summary dict.

    Written to a temporary file and moved into place, so an interrupted export
    cannot leave a truncated seed -- which would make the next reset load a
    partial catalogue, or none at all.
    """
    temp_path = CSV_PATH.with_name(CSV_PATH.name + ".tmp")
    CSV_PATH.parent.mkdir(parents=True, exist_ok=True)

    try:
        with open(temp_path, "w", newline="") as handle:
            cursor.copy_expert(EXPORT_SQL, handle)

        with open(temp_path, newline="") as handle:
            rows = sum(1 for _ in csv.DictReader(handle))

        if rows == 0:
            raise ValueError("refusing to write an empty seed: the export produced 0 rows")

        os.replace(temp_path, CSV_PATH)
    finally:
        if temp_path.exists():
            temp_path.unlink(missing_ok=True)

    return {
        "rows": rows,
        "path": str(CSV_PATH.relative_to(REPO_ROOT)),
        "reset_script_updated": _update_expected_cards(rows),
    }
