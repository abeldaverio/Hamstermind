import streamlit as st
from init_db import db
from image_proxy import fetch_image

st.set_page_config(page_title="Hamster Editor", layout="wide")

st.title("✏️ Hamster Metadata Editor")
st.markdown("Easily view hamster entries, update their names and descriptions, and save changes to PostgreSQL.")

# Initialize session state for tracking unsaved edits or messages
if "success_msg" not in st.session_state:
    st.session_state.success_msg = ""

if st.session_state.success_msg:
    st.success(st.session_state.success_msg)
    st.session_state.success_msg = ""

# --- SEARCH & FILTER BAR ---
search_query = st.text_input("🔍 Search by name or description:", "")

# Fetch records from PostgreSQL
try:
    if search_query.strip():
        query_str = """
            SELECT id, name, description, artist, url, rarity
            FROM "hamsters"
            WHERE name ILIKE %s OR description ILIKE %s
            ORDER BY name ASC;
        """
        pattern = f"%{search_query.strip()}%"
        db.cursor.execute(query_str, (pattern, pattern))
    else:
        db.cursor.execute('SELECT id, name, description, artist, url, rarity FROM "hamsters" ORDER BY name ASC;')

    records = db.cursor.fetchall()
except Exception as e:
    st.error(f"Database error: {e}")
    records = []

st.info(f"Showing **{len(records)}** entry/entries.")

if not records:
    st.warning("No hamsters match your query.")
else:
    # Use a Streamlit form to allow editing multiple entries before committing
    with st.form("edit_hamsters_form"):
        updated_data = []

        cols_per_row = 2
        rows = [records[i:i + cols_per_row] for i in range(0, len(records), cols_per_row)]

        for row in rows:
            cols = st.columns(cols_per_row)
            for idx, record in enumerate(row):
                hamster_id, name, description, artist, url, rarity = record

                with cols[idx]:
                    st.markdown(f"### {name}")

                    # Layout: Image on left, fields on right
                    img_col, field_col = st.columns([1, 2])

                    with img_col:
                        # Fetched server-side: the CDN sets cross-origin-resource-policy:
                        # same-origin, so a browser refuses st.image(url). See image_proxy.
                        image_bytes = fetch_image(url)
                        if image_bytes:
                            st.image(image_bytes, use_container_width=True)
                        else:
                            st.warning("⚠️ Image load error")
                        st.caption(f"**Rarity:** `{rarity or 'N/A'}`")
                        st.caption(f"**Artist:** {artist}")

                    with field_col:
                        # Editable inputs pre-filled with existing DB values
                        new_name = st.text_input(
                            "Name",
                            value=name,
                            key=f"name_{hamster_id}"
                        )
                        new_desc = st.text_area(
                            "Description",
                            value=description,
                            height=120,
                            key=f"desc_{hamster_id}"
                        )

                        # Store modified values for submission batch
                        updated_data.append((new_name, new_desc, hamster_id))

                    st.markdown("---")

        # Submit button at bottom
        submit = st.form_submit_button("💾 Save All Changes", type="primary", use_container_width=True)

        if submit:
            try:
                # Update PostgreSQL inside a single transaction batch
                update_query = 'UPDATE "hamsters" SET name = %s, description = %s WHERE id = %s;'
                for name_val, desc_val, h_id in updated_data:
                    db.cursor.execute(update_query, (name_val, desc_val, h_id))

                db.connection.commit()
                st.session_state.success_msg = f"Successfully updated {len(updated_data)} entry/entries!"
                st.rerun()
            except Exception as e:
                db.connection.rollback()
                st.error(f"Error saving changes: {e}")
