"""Shared Postgres handle for the scripts and Streamlit apps in this folder.

Why this reconnects
-------------------
This used to connect once at import time and close in ``__del__``. That breaks
under the project's most frequent operation: ``scripts/db-reset.sh`` runs
``docker compose down -v``, which destroys the container. A long-running
Streamlit app is then left holding a dead socket, and every page it renders
fails with ``cursor already closed`` or ``server closed the connection`` until
somebody restarts it — with no hint that a restart is what's needed.

So ``connection`` and ``cursor`` are properties that reconnect when the handle
is gone. The check is deliberately cheap and does **no** I/O and **no**
rollback: ``app_modify_name_and_desc.py`` issues many ``UPDATE``s through
``db.cursor`` and commits once at the end, so a rollback on property access
would silently discard the edits.

A socket that died while the object still looks open is only detected when a
query actually runs, so callers that must survive a container restart should use
``run()``, which retries once on a connection-level error.
"""

import os

import psycopg2

# Defaults match database/.env.example, so the scripts work with no environment
# set at all. The overrides matter when the published host port moves: two
# checkouts of this repo both publish 5432, so one of them has to use a
# docker-compose.override.yaml and then needs POSTGRES_PORT to match.
#
#     POSTGRES_PORT=15432 streamlit run app.py
DSN = dict(
    dbname=os.environ.get("POSTGRES_DB", "hamstermind_db"),
    user=os.environ.get("POSTGRES_USER", "root"),
    password=os.environ.get("POSTGRES_PASSWORD", "root"),
    host=os.environ.get("POSTGRES_HOST", "localhost"),
    port=os.environ.get("POSTGRES_PORT", "5432"),
)

# Raised when the connection itself is gone, as opposed to a bad query.
CONNECTION_ERRORS = (psycopg2.InterfaceError, psycopg2.OperationalError)


class database:
    def __init__(self) -> None:
        self._connection = None
        self._cursor = None

    # ── connection management ───────────────────────────────────────────────
    def _is_live(self) -> bool:
        """Cheap, I/O-free check. See the module docstring on why it stays cheap."""
        if self._connection is None or self._connection.closed:
            return False
        return self._cursor is not None and not self._cursor.closed

    def _open(self) -> None:
        self._connection = psycopg2.connect(**DSN)
        self._cursor = self._connection.cursor()

    def reconnect(self) -> None:
        """Drop whatever is left and open a fresh connection."""
        for handle in (self._cursor, self._connection):
            try:
                if handle is not None and not handle.closed:
                    handle.close()
            except psycopg2.Error:
                pass
        self._connection = None
        self._cursor = None
        self._open()

    @property
    def connection(self):
        if not self._is_live():
            self.reconnect()
        return self._connection

    @property
    def cursor(self):
        if not self._is_live():
            self.reconnect()
        return self._cursor

    # ── queries ─────────────────────────────────────────────────────────────
    def run(self, query, params=None, commit: bool = False):
        """Execute a query, reconnecting once if the connection died.

        Use this for a standalone statement that should survive a container
        restart. Do not use it for a multi-statement transaction: the retry
        would replay only the failed statement, not the ones before it.
        """
        for attempt in (1, 2):
            try:
                self.cursor.execute(query, params)
                if commit:
                    self.connection.commit()
                return self.cursor
            except CONNECTION_ERRORS:
                if attempt == 2:
                    raise
                self.reconnect()
        raise AssertionError("unreachable")

    def exec(self, query):
        """Kept for the existing callers in this folder."""
        return self.run(query, commit=True)

    def close(self) -> None:
        for handle in (self._cursor, self._connection):
            try:
                if handle is not None and not handle.closed:
                    handle.close()
            except psycopg2.Error:
                pass


# No __del__: it used to close this shared connection whenever the interpreter
# got around to collecting the object, which is one of the ways the apps ended
# up on a closed cursor. Process exit closes the socket anyway.
db = database()
