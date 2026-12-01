"""Fetch card images server-side so a browser will display them.

Why this exists
---------------
Instagram's CDN serves every image with:

    cross-origin-resource-policy: same-origin

which tells browsers to refuse the image to any page on a different origin. A
Streamlit app runs on ``localhost:8501``, so ``st.image(url)`` -- which just puts
the URL in an ``<img src>`` -- is blocked by the browser. The request itself
succeeds (HTTP 200); Chrome simply declines to render the result, and devtools
shows the 302 hop rather than an obvious error.

This is not specific to the derived ``/p/<shortcode>/media/?size=l`` links: the
old signed ``scontent-*.cdninstagram.com`` URLs carry the same header and are
blocked identically. Verified in headless Chromium, both forms -> BLOCKED.

The Android app is unaffected. CORP is enforced by browsers only; Coil and
OkHttp do not implement it, so hotlinking works there -- which is what makes the
project's "never store the images" decision viable.

So: fetch the bytes in Python and pass them to ``st.image()``. Streamlit then
serves them from its own origin and CORP never comes into play. Nothing is
written to disk -- this is a per-session in-memory cache, not image storage.
"""

from __future__ import annotations

import streamlit as st
import requests

TIMEOUT = 15
# One session's browsing re-renders the same grid repeatedly; without a cache
# every Streamlit rerun would re-fetch all 280 images.
CACHE_TTL = 3600


@st.cache_data(ttl=CACHE_TTL, show_spinner=False)
def fetch_image(url: str) -> bytes | None:
    """Return the image bytes, or None if it could not be fetched.

    Returning None rather than raising lets the caller render a placeholder: a
    deleted post 404s for good, and that must not break the page.
    """
    if not url:
        return None
    try:
        response = requests.get(url, timeout=TIMEOUT)
        if response.status_code != 200:
            return None
        if not response.headers.get("content-type", "").startswith("image/"):
            return None
        return response.content
    except requests.RequestException:
        return None
