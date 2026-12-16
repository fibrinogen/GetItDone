from __future__ import annotations

import os
import secrets
from dataclasses import dataclass
from pathlib import Path


@dataclass(frozen=True)
class Settings:
    data_dir: Path
    db_path: Path
    uploads_dir: Path
    secret_key: str
    admin_username: str
    admin_password: str
    admin_display_name: str
    max_upload_bytes: int
    token_ttl_seconds: int


def _resolve_secret_key(data_dir: Path) -> str:
    env_secret = os.getenv("GETITDONE_SECRET_KEY", "").strip()
    if env_secret and env_secret != "dev-insecure-change-me":
        return env_secret

    secret_file = data_dir / ".secret_key"
    if secret_file.exists():
        stored = secret_file.read_text(encoding="utf-8").strip()
        if stored:
            return stored

    generated = secrets.token_urlsafe(48)
    secret_file.write_text(generated, encoding="utf-8")
    try:
        os.chmod(secret_file, 0o600)
    except OSError:
        pass
    return generated


def load_settings() -> Settings:
    data_dir = Path(os.getenv("GETITDONE_DATA_DIR", "./data")).resolve()
    uploads_dir = data_dir / "uploads"
    data_dir.mkdir(parents=True, exist_ok=True)
    uploads_dir.mkdir(parents=True, exist_ok=True)

    max_mb = max(1, int(os.getenv("GETITDONE_MAX_UPLOAD_MB", "10")))
    ttl_days = max(1, int(os.getenv("GETITDONE_TOKEN_TTL_DAYS", "180")))

    return Settings(
        data_dir=data_dir,
        db_path=data_dir / "getitdone.db",
        uploads_dir=uploads_dir,
        secret_key=_resolve_secret_key(data_dir),
        admin_username=os.getenv("GETITDONE_ADMIN_USERNAME", "admin").strip() or "admin",
        admin_password=os.getenv("GETITDONE_ADMIN_PASSWORD", "").strip(),
        admin_display_name=os.getenv("GETITDONE_ADMIN_DISPLAY_NAME", "Administrator").strip()
        or "Administrator",
        max_upload_bytes=max_mb * 1024 * 1024,
        token_ttl_seconds=ttl_days * 86400,
    )
