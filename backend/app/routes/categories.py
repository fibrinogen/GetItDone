from __future__ import annotations

import sqlite3

from fastapi import APIRouter, Depends, HTTPException, status

from app.auth import AuthUser, get_current_user
from app.db import get_db, utc_now_iso
from app.models import CategoryCreateRequest, CategoryOut, CategoryUpdateRequest

router = APIRouter(prefix="/api/categories", tags=["categories"])


def _row_to_category(row: sqlite3.Row) -> CategoryOut:
    return CategoryOut(
        id=int(row["id"]),
        name=str(row["name"]),
        color=str(row["color"]),
        created_at=str(row["created_at"]),
    )


@router.get("", response_model=list[CategoryOut])
def list_categories(
    _: AuthUser = Depends(get_current_user),
    conn: sqlite3.Connection = Depends(get_db),
) -> list[CategoryOut]:
    rows = conn.execute(
        "SELECT id, name, color, created_at FROM categories ORDER BY name COLLATE NOCASE ASC"
    ).fetchall()
    return [_row_to_category(row) for row in rows]


@router.post("", response_model=CategoryOut, status_code=status.HTTP_201_CREATED)
def create_category(
    payload: CategoryCreateRequest,
    user: AuthUser = Depends(get_current_user),
    conn: sqlite3.Connection = Depends(get_db),
) -> CategoryOut:
    existing = conn.execute(
        "SELECT 1 FROM categories WHERE name = ?",
        (payload.name,),
    ).fetchone()
    if existing is not None:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="Diese Kategorie existiert bereits.",
        )

    now = utc_now_iso()
    cur = conn.execute(
        "INSERT INTO categories (name, color, created_by, created_at) VALUES (?, ?, ?, ?)",
        (payload.name, payload.color, user.id, now),
    )
    conn.commit()
    row = conn.execute(
        "SELECT id, name, color, created_at FROM categories WHERE id = ?",
        (cur.lastrowid,),
    ).fetchone()
    assert row is not None
    return _row_to_category(row)


@router.patch("/{category_id}", response_model=CategoryOut)
def update_category(
    category_id: int,
    payload: CategoryUpdateRequest,
    _: AuthUser = Depends(get_current_user),
    conn: sqlite3.Connection = Depends(get_db),
) -> CategoryOut:
    row = conn.execute(
        "SELECT id, name, color, created_at FROM categories WHERE id = ?",
        (category_id,),
    ).fetchone()
    if row is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Kategorie nicht gefunden.")

    new_name = payload.name.strip() if payload.name is not None else str(row["name"])
    if not new_name:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Kategoriename darf nicht leer sein.",
        )
    new_color = payload.color if payload.color is not None else str(row["color"])

    conflict = conn.execute(
        "SELECT 1 FROM categories WHERE name = ? AND id != ?",
        (new_name, category_id),
    ).fetchone()
    if conflict is not None:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="Eine andere Kategorie trägt bereits diesen Namen.",
        )

    conn.execute(
        "UPDATE categories SET name = ?, color = ? WHERE id = ?",
        (new_name, new_color, category_id),
    )
    conn.commit()
    updated = conn.execute(
        "SELECT id, name, color, created_at FROM categories WHERE id = ?",
        (category_id,),
    ).fetchone()
    assert updated is not None
    return _row_to_category(updated)


@router.delete("/{category_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_category(
    category_id: int,
    _: AuthUser = Depends(get_current_user),
    conn: sqlite3.Connection = Depends(get_db),
) -> None:
    cur = conn.execute("DELETE FROM categories WHERE id = ?", (category_id,))
    conn.commit()
    if cur.rowcount == 0:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Kategorie nicht gefunden.")
