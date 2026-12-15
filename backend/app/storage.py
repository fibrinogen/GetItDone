from __future__ import annotations

from pathlib import Path
from uuid import uuid4

IMAGE_SIGNATURES: list[tuple[bytes, str, str]] = [
    (b"\x89PNG\r\n\x1a\n", "image/png", "png"),
    (b"\xff\xd8\xff", "image/jpeg", "jpg"),
    (b"GIF87a", "image/gif", "gif"),
    (b"GIF89a", "image/gif", "gif"),
]


class ImageValidationError(ValueError):
    """Raised when an uploaded image fails size or type checks."""


def detect_image_type(data: bytes) -> tuple[str, str] | None:
    """Detect supported raster image MIME type and extension via magic bytes."""
    for signature, mime_type, ext in IMAGE_SIGNATURES:
        if data.startswith(signature):
            return mime_type, ext

    if len(data) >= 12 and data[:4] == b"RIFF" and data[8:12] == b"WEBP":
        return "image/webp", "webp"

    return None


def save_uploaded_image(
    data: bytes,
    uploads_dir: Path,
    max_bytes: int,
) -> tuple[str, str, int]:
    """Validate an image payload and write it to disk with a UUID filename."""
    size = len(data)
    if size == 0:
        raise ImageValidationError("Die hochgeladene Datei ist leer.")
    if size > max_bytes:
        max_mb = max_bytes // (1024 * 1024)
        raise ImageValidationError(f"Bild überschreitet das Limit von {max_mb} MB.")

    detected = detect_image_type(data)
    if detected is None:
        raise ImageValidationError(
            "Ungültiges Bildformat. Erlaubt sind PNG, JPEG, GIF und WebP."
        )

    mime_type, ext = detected
    stored_name = f"{uuid4().hex}.{ext}"
    target_path = uploads_dir / stored_name
    target_path.write_bytes(data)
    return stored_name, mime_type, size
