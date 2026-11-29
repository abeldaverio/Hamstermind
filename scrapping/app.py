import streamlit as st
from init_db import db
from image_proxy import fetch_image

# Page layout configuration
st.set_page_config(page_title="Hamster Meme Manager", layout="wide")

st.title("🐹 Almarts27 Hamster Database Manager")
st.markdown("Browse through your saved database entries, select multiple items, and delete them in bulk.")

# Fetch all records from PostgreSQL
try:
    db.cursor.execute('SELECT id, name, description, artist, url, source FROM "hamsters";')
    records = db.cursor.fetchall()
except Exception as e:
    st.error(f"Database error: {e}")
    records = []

if not records:
    st.warning("No hamsters found in the database yet.")
else:
    # Initialize session state tracking for selected IDs if not already present
    if "selected_ids" not in st.session_state:
        st.session_state.selected_ids = set()

    # --- TOP BULK ACTION BAR ---
    col_info, col_btn = st.columns([3, 1])
    with col_info:
        st.info(f"Total entries in database: **{len(records)}** | Selected: **{len(st.session_state.selected_ids)}**")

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
            hamster_id, name, description, artist, url, source = record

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

                st.caption(f"**Artist:** {artist}\n\n**Desc:** {description}")
                st.markdown("---")
