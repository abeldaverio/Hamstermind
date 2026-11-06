import os
import re
import instaloader
from init_db import db

# Initialize Instaloader
L = instaloader.Instaloader(
    download_videos=False,
    download_video_thumbnails=False,
    save_metadata=False,
    compress_json=False
)

def extract_shortcode(source_url):
    """Extracts the Instagram post shortcode from the source URL."""
    match = re.search(r'/p/([A-Za-z0-9_-]+)', source_url)
    if match:
        return match.group(1)
    return None

def assign_rarities():
    print("Fetching existing hamsters from database...")
    try:
        db.cursor.execute('SELECT id, source FROM "hamsters";')
        rows = db.cursor.fetchall()
    except Exception as e:
        print(f"Database fetch error: {e}")
        return

    if not rows:
        print("No hamsters found in the database.")
        return

    hamster_likes = []

    print("Fetching like counts from Instagram posts...")
    for hamster_id, source in rows:
        shortcode = extract_shortcode(source)
        likes = 0

        if shortcode:
            try:
                post = instaloader.Post.from_shortcode(L.context, shortcode)
                likes = post.likes
            except Exception as e:
                print(f"Could not fetch likes for shortcode {shortcode}: {e}")

        hamster_likes.append((hamster_id, likes))

    # Sort hamsters by likes in descending order (highest likes = highest rarity potential)
    hamster_likes.sort(key=lambda x: x[1], reverse=True)

    total_items = len(hamster_likes)
    print(f"Total hamsters to classify: {total_items}")

    # Calculate tier boundary indexes based on your exact percentages
    idx_legendary = int(total_items * 0.05)
    idx_ultra_rare = idx_legendary + int(total_items * 0.15)
    idx_rare = idx_ultra_rare + int(total_items * 0.30)

    print("Updating database with calculated rarities...")

    for i, (hamster_id, likes) in enumerate(hamster_likes):
        if i < idx_legendary:
            tier = 'legendary'
        elif i < idx_ultra_rare:
            tier = 'ultra-rare'
        elif i < idx_rare:
            tier = 'rare'
        else:
            tier = 'common'

        try:
            db.cursor.execute(
                'UPDATE "hamsters" SET rarity = %s WHERE id = %s;',
                (tier, hamster_id)
            )
            db.connection.commit()
            print(f"Hamster {hamster_id} ({likes} likes) -> **{tier.upper()}**")
        except Exception as e:
            print(f"Error updating record {hamster_id}: {e}")

    print("Rarity migration completed successfully!")

if __name__ == "__main__":
    assign_rarities()
