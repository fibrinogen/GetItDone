from __future__ import annotations

import sqlite3
from collections import defaultdict

from fastapi import HTTPException, status

from app.auth import AuthUser
from app.models import (
    AttachmentOut,
    CategoryOut,
    EffortLevel,
    ItemKind,
    ItemOut,
    Priority,
    SubtaskOut,
    TodoStatus,
    UserSummary,
)
from app.urls import extract_urls

PRIORITY_ORDER_SQL = """
CASE i.priority
    WHEN 'urgent' THEN 4
    WHEN 'high' THEN 3
    WHEN 'medium' THEN 2
    ELSE 1
END
"""


def fetch_item_or_404(conn: sqlite3.Connection, item_id: int) -> sqlite3.Row:
    row = conn.execute("SELECT * FROM items WHERE id = ?", (item_id,)).fetchone()
    if row is None:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Eintrag nicht gefunden.",
        )
    return row


def can_view_item(conn: sqlite3.Connection, item: sqlite3.Row, user: AuthUser) -> bool:
    if (
        int(item["owner_id"]) == user.id
        or (item["assignee_id"] is not None and int(item["assignee_id"]) == user.id)
        or bool(item["is_shared"])
    ):
        return True

    shared = conn.execute(
        "SELECT 1 FROM item_shares WHERE item_id = ? AND user_id = ?",
        (item["id"], user.id),
    ).fetchone()
    return shared is not None


def require_view_item(conn: sqlite3.Connection, item_id: int, user: AuthUser) -> sqlite3.Row:
    item = fetch_item_or_404(conn, item_id)
    if not can_view_item(conn, item, user):
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Kein Zugriff auf diesen Eintrag.",
        )
    return item


def require_edit_item(conn: sqlite3.Connection, item_id: int, user: AuthUser) -> sqlite3.Row:
    # Collaborators with view permission can update content, priority, categories, done state, and images.
    return require_view_item(conn, item_id, user)


def validate_user_ids(conn: sqlite3.Connection, user_ids: list[int]) -> list[int]:
    unique_ids = list(dict.fromkeys(user_ids))
    if not unique_ids:
        return []
    placeholders = ",".join("?" for _ in unique_ids)
    rows = conn.execute(
        f"SELECT id FROM users WHERE id IN ({placeholders}) AND is_active = 1",
        unique_ids,
    ).fetchall()
    found = {int(r["id"]) for r in rows}
    missing = [uid for uid in unique_ids if uid not in found]
    if missing:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Unbekannter oder inaktiver Benutzer: {missing[0]}",
        )
    return unique_ids


def validate_category_ids(conn: sqlite3.Connection, category_ids: list[int]) -> list[int]:
    unique_ids = list(dict.fromkeys(category_ids))
    if not unique_ids:
        return []
    placeholders = ",".join("?" for _ in unique_ids)
    rows = conn.execute(
        f"SELECT id FROM categories WHERE id IN ({placeholders})",
        unique_ids,
    ).fetchall()
    found = {int(r["id"]) for r in rows}
    missing = [cid for cid in unique_ids if cid not in found]
    if missing:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Unbekannte Kategorie: {missing[0]}",
        )
    return unique_ids


def hydrate_items(
    conn: sqlite3.Connection,
    item_rows: list[sqlite3.Row],
    current_user: AuthUser,
) -> list[ItemOut]:
    if not item_rows:
        return []

    item_ids = [int(row["id"]) for row in item_rows]
    placeholders = ",".join("?" for _ in item_ids)

    user_ids: set[int] = set()
    for row in item_rows:
        user_ids.add(int(row["owner_id"]))
        if row["assignee_id"] is not None:
            user_ids.add(int(row["assignee_id"]))

    share_rows = conn.execute(
        f"SELECT item_id, user_id FROM item_shares WHERE item_id IN ({placeholders})",
        item_ids,
    ).fetchall()
    shares_by_item: dict[int, list[int]] = defaultdict(list)
    for row in share_rows:
        uid = int(row["user_id"])
        shares_by_item[int(row["item_id"])].append(uid)
        user_ids.add(uid)

    user_placeholders = ",".join("?" for _ in user_ids)
    user_rows = conn.execute(
        f"SELECT id, username, display_name FROM users WHERE id IN ({user_placeholders})",
        list(user_ids),
    ).fetchall()
    users_by_id = {
        int(row["id"]): UserSummary(
            id=int(row["id"]),
            username=str(row["username"]),
            display_name=str(row["display_name"]),
        )
        for row in user_rows
    }

    category_rows = conn.execute(
        f"""
        SELECT ic.item_id, c.id, c.name, c.color, c.created_at
        FROM item_categories ic
        JOIN categories c ON c.id = ic.category_id
        WHERE ic.item_id IN ({placeholders})
        ORDER BY c.name COLLATE NOCASE ASC
        """,
        item_ids,
    ).fetchall()
    categories_by_item: dict[int, list[CategoryOut]] = defaultdict(list)
    for row in category_rows:
        categories_by_item[int(row["item_id"])].append(
            CategoryOut(
                id=int(row["id"]),
                name=str(row["name"]),
                color=str(row["color"]),
                created_at=str(row["created_at"]),
            )
        )

    attachment_rows = conn.execute(
        f"""
        SELECT id, item_id, original_name, mime_type, size_bytes, created_at
        FROM attachments
        WHERE item_id IN ({placeholders})
        ORDER BY id ASC
        """,
        item_ids,
    ).fetchall()
    attachments_by_item: dict[int, list[AttachmentOut]] = defaultdict(list)
    for row in attachment_rows:
        att_id = int(row["id"])
        attachments_by_item[int(row["item_id"])].append(
            AttachmentOut(
                id=att_id,
                item_id=int(row["item_id"]),
                original_name=str(row["original_name"]),
                mime_type=str(row["mime_type"]),
                size_bytes=int(row["size_bytes"]),
                url=f"/api/images/{att_id}",
                created_at=str(row["created_at"]),
            )
        )

    subtask_rows = conn.execute(
        f"""
        SELECT id, item_id, title, done, position
        FROM subtasks
        WHERE item_id IN ({placeholders})
        ORDER BY position ASC, id ASC
        """,
        item_ids,
    ).fetchall()
    subtasks_by_item: dict[int, list[SubtaskOut]] = defaultdict(list)
    for row in subtask_rows:
        subtasks_by_item[int(row["item_id"])].append(
            SubtaskOut(
                id=int(row["id"]),
                title=str(row["title"]),
                done=bool(row["done"]),
                position=int(row["position"]),
            )
        )

    result: list[ItemOut] = []
    for row in item_rows:
        item_id = int(row["id"])
        owner_id = int(row["owner_id"])
        assignee_id = int(row["assignee_id"]) if row["assignee_id"] is not None else None
        title = str(row["title"])
        body = str(row["body"])

        result.append(
            ItemOut(
                id=item_id,
                kind=ItemKind(str(row["kind"])),
                title=title,
                body=body,
                done=bool(row["done"]),
                status=TodoStatus(str(row["status"])),
                priority=Priority(str(row["priority"])),
                is_shared=bool(row["is_shared"]),
                is_focus=bool(row["is_focus"]),
                is_parked=bool(row["is_parked"]),
                effort=EffortLevel(str(row["effort"])) if row["effort"] is not None else None,
                due_at=str(row["due_at"]) if row["due_at"] is not None else None,
                owner=users_by_id[owner_id],
                assignee=users_by_id.get(assignee_id) if assignee_id is not None else None,
                shared_users=[
                    users_by_id[uid]
                    for uid in shares_by_item.get(item_id, [])
                    if uid in users_by_id
                ],
                categories=categories_by_item.get(item_id, []),
                attachments=attachments_by_item.get(item_id, []),
                subtasks=subtasks_by_item.get(item_id, []),
                detected_urls=extract_urls(title, body),
                can_manage_sharing=(owner_id == current_user.id or current_user.is_admin),
                client_uuid=str(row["client_uuid"]) if row["client_uuid"] is not None else None,
                created_at=str(row["created_at"]),
                updated_at=str(row["updated_at"]),
            )
        )
    return result
