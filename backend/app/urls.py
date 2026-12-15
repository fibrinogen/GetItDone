from __future__ import annotations

import re

URL_PATTERN = re.compile(r"https?://[^\s<>\"']+", re.IGNORECASE)
TRAILING_PUNCTUATION = ".,);:!?"


def extract_urls(*texts: str) -> list[str]:
    """Extract unique http/https URLs from plain-text fields while preserving order."""
    seen: set[str] = set()
    urls: list[str] = []
    for text in texts:
        if not text:
            continue
        for match in URL_PATTERN.findall(text):
            cleaned = match.rstrip(TRAILING_PUNCTUATION)
            if cleaned and cleaned not in seen:
                seen.add(cleaned)
                urls.append(cleaned)
    return urls
