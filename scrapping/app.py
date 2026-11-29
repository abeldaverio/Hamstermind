import streamlit as st
from init_db import db
from image_proxy import fetch_image
from seed_export import export_seed, seed_row_count

# Page layout configuration
st.set_page_config(page_title="Hamster Meme Manager", layout="wide")

st.title("🐹 Almarts27 Hamster Database Manager")
st.markdown("Browse through your saved database entries, select multiple items, and delete them in bulk.")

# Fetch all records from PostgreSQL.
#
# The ORDER BY is not cosmetic. Without it Postgres returns rows in physical
# order, which CHANGES after each delete -- the grid reshuffles under you
# mid-review and you lose your place in 280 cards. `rarity` is an enum declared
# legendary < ultra-rare < rare < common, so this walks the rarest first.
#
# Goes through db.run() so that a `db-reset.sh` while the app is open reconnects
# instead of leaving every page stuck on "cursor already closed".
try:
    records = db.run(
        'SELECT id, name, description, artist, url, source, rarity FROM "hamsters"'
        " ORDER BY rarity NULLS LAST, name ASC;"
    ).fetchall()
except Exception as e:
    st.error(f"Database error: {e}")
    records = []

if not records:
    st.warning("No hamsters found in the database yet.")
else:
    # Initialize session state tracking for selected IDs if not already present
    if "selected_ids" not in st.session_state:
        st.session_state.selected_ids = set()

    # Survives the rerun that follows a successful export.
    if st.session_state.get("export_msg"):
        st.success(st.session_state.export_msg)
        st.session_state.export_msg = ""

    # --- TOP BULK ACTION BAR ---
    #
    # The seed count is shown next to the live count because that difference is
    # the thing people get wrong: deletions live only in the database until the
    # CSV is exported, and the next `db-reset.sh` silently brings them back.
    seeded = seed_row_count()
    unsaved = None if seeded is None else seeded - len(records)

    col_info, col_btn, col_export = st.columns([3, 1, 1])
    with col_info:
        st.info(
            f"In database: **{len(records)}** | "
            f"In seed CSV: **{seeded if seeded is not None else '?'}** | "
            f"Selected: **{len(st.session_state.selected_ids)}**"
        )
        if unsaved:
            st.warning(
                f"⚠️ **{unsaved} deletion(s) not exported yet.** They exist only in the "
                "database. Running `db-reset.sh` now would bring those cards back — "
                "export the seed to make it permanent."
            )

    with col_export:
        if st.button("📤 Export seed CSV", use_container_width=True):
            try:
                result = export_seed(db.cursor)
                note = " and updated `EXPECTED_CARDS` in `db-reset.sh`" if result["reset_script_updated"] else ""
                st.session_state.export_msg = (
                    f"Wrote **{result['rows']}** cards to `{result['path']}`{note}. "
                    "Commit it so nobody has to redo this:\n\n"
                    f"```\ngit add {result['path']} scripts/db-reset.sh\n"
                    'git commit -m "chore(data): drop the rejected cards"\ngit push\n```'
                )
                st.rerun()
            except Exception as e:
                st.error(f"Export failed, the seed CSV was left untouched: {e}")

    with col_btn:
        if st.button("🗑️ Delete Selected", type="primary", disabled=len(st.session_state.selected_ids) == 0):
            try:
                # Convert set to tuple for SQL IN clause safely
                ids_to_delete = tuple(st.session_state.selected_ids)
                if len(ids_to_delete) == 1:
                    db.cursor.execute('DELETE FROM "hamsters" WHERE id = %s;', (ids_to_delete[0],))
                else:
                    db.cursor.execute('DELETE FROM "hamsters" WHERE id IN %s;', (ids_to_delete,))

                db.connection.commit()
                st.success(f"Successfully deleted {len(ids_to_delete)} selected item(s)!")
                st.session_state.selected_ids.clear()
                st.rerun()
            except Exception as e:
                st.error(f"Error during bulk deletion: {e}")

    st.markdown("---")

    # --- GRID DISPLAY ---
    cols_per_row = 3
    rows = [records[i:i + cols_per_row] for i in range(0, len(records), cols_per_row)]

    for row in rows:
        cols = st.columns(cols_per_row)
        for idx, record in enumerate(row):
            hamster_id, name, description, artist, url, source, rarity = record

            with cols[idx]:
                # Checkbox for selecting the item
                is_checked = hamster_id in st.session_state.selected_ids
                selected = st.checkbox(f"Select **{name}**", value=is_checked, key=f"chk_{hamster_id}")

                # Update session state based on checkbox state changes
                if selected:
                    st.session_state.selected_ids.add(hamster_id)
                else:
                    st.session_state.selected_ids.discard(hamster_id)

                # Display image safely
                # Fetched server-side: the CDN sets cross-origin-resource-policy:
                # same-origin, so a browser refuses st.image(url). See image_proxy.
                image_bytes = fetch_image(url)
                if image_bytes:
                    st.image(image_bytes, use_container_width=True)
                else:
                    st.warning("⚠️ Image failed to load from URL.")

                st.caption(f"`{rarity or 'untiered'}` · **{artist}**\n\n{description}")
                st.markdown("---")
