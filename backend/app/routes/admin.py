from __future__ import annotations

import sqlite3

from fastapi import APIRouter, Depends, HTTPException, status

from app.auth import AuthUser, hash_password, require_admin
from app.db import get_db, utc_now_iso
from app.models import CreateUserRequest, UpdateUserRequest, UserOut

router = APIRouter(prefix="/api/admin", tags=["admin"])


def _row_to_user_out(row: sqlite3.Row) -> UserOut:
    return UserOut(
        id=int(row["id"]),
        username=str(row["username"]),
        display_name=str(row["display_name"]),
        is_admin=bool(row["is_admin"]),
        is_active=bool(row["is_active"]),
        created_at=str(row["created_at"]),
    )


@router.get("/users", response_model=list[UserOut])
def list_users(
    _: AuthUser = Depends(require_admin),
    conn: sqlite3.Connection = Depends(get_db),
) -> list[UserOut]:
    rows = conn.execute(
        """
        SELECT id, username, display_name, is_admin, is_active, created_at
        FROM users
        ORDER BY id ASC
        """
    ).fetchall()
    return [_row_to_user_out(row) for row in rows]


@router.post("/users", response_model=UserOut, status_code=status.HTTP_201_CREATED)
def create_user(
    payload: CreateUserRequest,
    _: AuthUser = Depends(require_admin),
    conn: sqlite3.Connection = Depends(get_db),
) -> UserOut:
    existing = conn.execute(
        "SELECT 1 FROM users WHERE username = ?",
        (payload.username,),
    ).fetchone()
    if existing is not None:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="Dieser Benutzername ist bereits vergeben.",
        )

    now = utc_now_iso()
    cur = conn.execute(
        """
        INSERT INTO users (username, display_name, password_hash, is_admin, is_active, token_version, created_at)
        VALUES (?, ?, ?, ?, 1, 1, ?)
        """,
        (
            payload.username,
            payload.display_name,
            hash_password(payload.password),
            int(payload.is_admin),
            now,
        ),
    )
    conn.commit()
    row = conn.execute(
        "SELECT id, username, display_name, is_admin, is_active, created_at FROM users WHERE id = ?",
        (cur.lastrowid,),
    ).fetchone()
    assert row is not None
    return _row_to_user_out(row)


@router.patch("/users/{user_id}", response_model=UserOut)
def update_user(
    user_id: int,
    payload: UpdateUserRequest,
    admin: AuthUser = Depends(require_admin),
    conn: sqlite3.Connection = Depends(get_db),
) -> UserOut:
    target = conn.execute(
        "SELECT id, username, display_name, is_admin, is_active, token_version, created_at FROM users WHERE id = ?",
        (user_id,),
    ).fetchone()
    if target is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Benutzer nicht gefunden.")

    new_is_admin = bool(target["is_admin"]) if payload.is_admin is None else payload.is_admin
    new_is_active = bool(target["is_active"]) if payload.is_active is None else payload.is_active

    if user_id == admin.id and not new_is_active:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Du kannst dein eigenes Admin-Konto nicht deaktivieren.",
        )

    if bool(target["is_admin"]) and (not new_is_admin or not new_is_active):
        other_admins = conn.execute(
            "SELECT COUNT(*) FROM users WHERE is_admin = 1 AND is_active = 1 AND id != ?",
            (user_id,),
        ).fetchone()[0]
        if other_admins == 0:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Es muss mindestens ein aktiver Administrator erhalten bleiben.",
            )

    new_display = (
        payload.display_name.strip()
        if payload.display_name is not None
        else str(target["display_name"])
    )
    if not new_display:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Anzeigename darf nicht leer sein.",
        )

    token_version = int(target["token_version"])
    updates = ["display_name = ?", "is_admin = ?", "is_active = ?"]
    params: list[object] = [new_display, int(new_is_admin), int(new_is_active)]

    if payload.password is not None:
        updates.append("password_hash = ?")
        params.append(hash_password(payload.password))
        token_version += 1

    if not new_is_active and bool(target["is_active"]):
        token_version += 1

    updates.append("token_version = ?")
    params.append(token_version)
    params.append(user_id)

    conn.execute(f"UPDATE users SET {', '.join(updates)} WHERE id = ?", params)
    conn.commit()

    updated = conn.execute(
        "SELECT id, username, display_name, is_admin, is_active, created_at FROM users WHERE id = ?",
        (user_id,),
    ).fetchone()
    assert updated is not None
    return _row_to_user_out(updated)
