from __future__ import annotations

import sqlite3
from pathlib import Path

from fastapi import APIRouter, Depends, File, HTTPException, Request, UploadFile, status
from fastapi.responses import FileResponse

from app.auth import AuthUser, get_current_user, get_current_user_for_media
from app.db import get_db, utc_now_iso
from app.items_repo import require_edit_item, require_view_item
from app.models import AttachmentOut
from app.storage import ImageValidationError, save_uploaded_image

router = APIRouter(prefix="/api", tags=["attachments"])


@router.post(
    "/items/{item_id}/images",
    response_model=AttachmentOut,
    status_code=status.HTTP_201_CREATED,
)
async def upload_item_image(
    item_id: int,
    request: Request,
    file: UploadFile = File(...),
    user: AuthUser = Depends(get_current_user),
    conn: sqlite3.Connection = Depends(get_db),
) -> AttachmentOut:
    require_edit_item(conn, item_id, user)
    settings = request.app.state.settings
    raw = await file.read(settings.max_upload_bytes + 1)

    try:
        stored_name, mime_type, size_bytes = save_uploaded_image(
            raw, settings.uploads_dir, settings.max_upload_bytes
        )
    except ImageValidationError as exc:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc)) from exc

    original_name = Path(file.filename or "image").name[:180] or "image"
    now = utc_now_iso()

    cur = conn.execute(
        """
        INSERT INTO attachments (
            item_id, stored_name, original_name, mime_type, size_bytes, created_by, created_at
        )
        VALUES (?, ?, ?, ?, ?, ?, ?)
        """,
        (item_id, stored_name, original_name, mime_type, size_bytes, user.id, now),
    )
    conn.execute("UPDATE items SET updated_at = ? WHERE id = ?", (now, item_id))
    conn.commit()

    att_id = int(cur.lastrowid)
    return AttachmentOut(
        id=att_id,
        item_id=item_id,
        original_name=original_name,
        mime_type=mime_type,
        size_bytes=size_bytes,
        url=f"/api/images/{att_id}",
        created_at=now,
    )


@router.get("/images/{attachment_id}")
def get_image(
    attachment_id: int,
    request: Request,
    user: AuthUser = Depends(get_current_user_for_media),
    conn: sqlite3.Connection = Depends(get_db),
) -> FileResponse:
    row = conn.execute(
        "SELECT id, item_id, stored_name, original_name, mime_type FROM attachments WHERE id = ?",
        (attachment_id,),
    ).fetchone()
    if row is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Bild nicht gefunden.")

    require_view_item(conn, int(row["item_id"]), user)
    file_path: Path = request.app.state.settings.uploads_dir / str(row["stored_name"])
    if not file_path.exists():
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Bilddatei fehlt.")

    return FileResponse(
        path=file_path,
        media_type=str(row["mime_type"]),
        headers={
            "X-Content-Type-Options": "nosniff",
            "Cache-Control": "private, max-age=3600",
        },
    )


@router.delete("/images/{attachment_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_image(
    attachment_id: int,
    request: Request,
    user: AuthUser = Depends(get_current_user),
    conn: sqlite3.Connection = Depends(get_db),
) -> None:
    row = conn.execute(
        "SELECT id, item_id, stored_name FROM attachments WHERE id = ?",
        (attachment_id,),
    ).fetchone()
    if row is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Bild nicht gefunden.")

    item_id = int(row["item_id"])
    require_edit_item(conn, item_id, user)

    conn.execute("DELETE FROM attachments WHERE id = ?", (attachment_id,))
    conn.execute("UPDATE items SET updated_at = ? WHERE id = ?", (utc_now_iso(), item_id))
    conn.commit()

    file_path: Path = request.app.state.settings.uploads_dir / str(row["stored_name"])
    if file_path.exists():
        file_path.unlink(missing_ok=True)
