import os
import uuid
import hashlib
from io import BytesIO
from PIL import Image
import instaloader
import requests

from init_db import db

# Initialize Instaloader
L = instaloader.Instaloader(
    download_videos=False,
    download_video_thumbnails=False,
    save_metadata=False,
    compress_json=False
)

TARGET_PROFILE = "almarts27"

def get_image_hash(image_bytes):
    return hashlib.md5(image_bytes).hexdigest()

def scrape_instagram_profile():
    seen_hashes = set()

    print(f"Fetching posts from Instagram profile: @{TARGET_PROFILE}...")
    try:
        profile = instaloader.Profile.from_username(L.context, TARGET_PROFILE)
    except Exception as e:
        print(f"Error loading profile: {e}")
        return

    post_count = 0
    for post in profile.get_posts():
        post_count += 1
        description = post.caption or "Almarts27 hamster artwork"
        source = f"https://www.instagram.com/p/{post.shortcode}/"

        # Check if the post has multiple images (sidecar) or just one
        if post.mediacount > 1:
            # Iterate through all sub-images in the carousel
            image_nodes = post.get_sidecar_nodes()
        else:
            # Single image post: wrap the main URL in a list format to loop uniformly
            image_nodes = [post]

        for node in image_nodes:
            # Handle attributes differently depending on whether it's a sidecar node or a standalone post
            img_url = node.display_url if hasattr(node, 'display_url') else node.url

            try:
                # Download image bytes
                response = requests.get(img_url, timeout=10)
                if response.status_code != 200:
                    continue

                img_bytes = response.content

                # Deduplicate by binary hash to avoid repeating
                file_hash = get_image_hash(img_bytes)
                if file_hash in seen_hashes:
                    continue
                seen_hashes.add(file_hash)

                # Pillow aspect ratio filtering
                pil_img = Image.open(BytesIO(img_bytes))
                width, height = pil_img.size
                ratio = width / height
                if not (0.70 <= ratio <= 1.30):
                    continue

                hamster_id = str(uuid.uuid4())
                name = f"Hamster IG {hamster_id[:6]}"
                artist = "@almarts27"

                # Insert into PostgreSQL using your db instance
                insert_query = """
                    INSERT INTO "hamsters" ("id", "name", "description", "artist", "url", "source")
                    VALUES (%s, %s, %s, %s, %s, %s);
                """
                db.cursor.execute(insert_query, (
                    hamster_id,
                    name,
                    description,
                    artist,
                    img_url,
                    source
                ))
                db.connection.commit()
                print(f"Successfully saved image from post: {name} ({source})")

            except Exception as e:
                print(f"Error processing image in post {post.shortcode}: {e}")

    print(f"Finished! Scanned {post_count} total posts from @{TARGET_PROFILE} (including carousels).")

if __name__ == "__main__":
    scrape_instagram_profile()
