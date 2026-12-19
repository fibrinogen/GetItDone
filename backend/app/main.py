from __future__ import annotations

import logging
import secrets
from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import FastAPI
from fastapi.responses import FileResponse
from fastapi.staticfiles import StaticFiles

from app.auth import hash_password
from app.config import Settings, load_settings
from app.db import init_db, open_connection, utc_now_iso
from app.routes import admin, attachments, auth, categories, items

logger = logging.getLogger("getitdone")
STATIC_DIR = Path(__file__).resolve().parent / "static"


def ensure_bootstrap_admin(settings: Settings) -> None:
    with open_connection(settings.db_path) as conn:
        admin_count = conn.execute("SELECT COUNT(*) FROM users WHERE is_admin = 1").fetchone()[0]
        if admin_count > 0:
            return

        password = settings.admin_password
        generated = False
        if not password:
            password = secrets.token_urlsafe(12)
            generated = True

        now = utc_now_iso()
        conn.execute(
            """
            INSERT INTO users (username, display_name, password_hash, is_admin, is_active, token_version, created_at)
            VALUES (?, ?, ?, 1, 1, 1, ?)
            """,
            (
                settings.admin_username,
                settings.admin_display_name,
                hash_password(password),
                now,
            ),
        )
        conn.commit()

        if generated:
            logger.warning(
                "Initialer Admin-Benutzer '%s' mit Einmal-Passwort erstellt: %s",
                settings.admin_username,
                password,
            )
        else:
            logger.info("Initialer Admin-Benutzer '%s' erstellt.", settings.admin_username)


def create_app(custom_settings: Settings | None = None) -> FastAPI:
    resolved_settings = custom_settings or load_settings()

    @asynccontextmanager
    async def lifespan(application: FastAPI):
        init_db(resolved_settings.db_path)
        ensure_bootstrap_admin(resolved_settings)
        yield

    application = FastAPI(
        title="GetItDone",
        version="1.0.0",
        lifespan=lifespan,
    )
    application.state.settings = resolved_settings

    @application.get("/api/health")
    def health() -> dict[str, str]:
        return {"status": "ok"}

    application.include_router(auth.router)
    application.include_router(admin.router)
    application.include_router(categories.router)
    application.include_router(items.router)
    application.include_router(attachments.router)

    if STATIC_DIR.exists():
        application.mount("/static", StaticFiles(directory=STATIC_DIR), name="static")

        @application.get("/", include_in_schema=False)
        def serve_index() -> FileResponse:
            return FileResponse(
                STATIC_DIR / "index.html",
                headers={"Cache-Control": "no-cache"},
            )

        @application.get("/favicon.ico", include_in_schema=False)
        def serve_favicon() -> FileResponse:
            return FileResponse(
                STATIC_DIR / "favicon.png",
                media_type="image/png",
                headers={"Cache-Control": "public, max-age=86400"},
            )

    return application


app = create_app()
