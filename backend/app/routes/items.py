from __future__ import annotations

import sqlite3
from pathlib import Path
from typing import Literal

from fastapi import APIRouter, Depends, HTTPException, Query, Request, status

from app.auth import AuthUser, get_current_user
from app.db import get_db, utc_now_iso
from app.items_repo import (
    PRIORITY_ORDER_SQL,
    hydrate_items,
    require_edit_item,
    require_view_item,
    validate_category_ids,
    validate_user_ids,
)
from app.models import (
    EffortLevel,
    ItemCreateRequest,
    ItemKind,
    ItemOut,
    ItemUpdateRequest,
    Priority,
    SubtaskInput,
    TodoStatus,
)

router = APIRouter(prefix="/api/items", tags=["items"])


def _replace_subtasks(
    conn: sqlite3.Connection, item_id: int, subtasks: list[SubtaskInput]
) -> None:
    conn.execute("DELETE FROM subtasks WHERE item_id = ?", (item_id,))
    for idx, sub in enumerate(subtasks):
        conn.execute(
            "INSERT INTO subtasks (item_id, title, done, position) VALUES (?, ?, ?, ?)",
            (item_id, sub.title, int(sub.done), idx),
        )


@router.get("", response_model=list[ItemOut])
def list_items(
    kind: ItemKind | None = None,
    scope: Literal["all", "mine", "assigned", "shared"] = "all",
    done: bool | None = None,
    status_filter: TodoStatus | None = Query(default=None, alias="status"),
    focus: bool | None = None,
    parked: bool | None = None,
    effort: EffortLevel | None = None,
    category_id: int | None = None,
    priority: Priority | None = None,
    q: str | None = Query(default=None, max_length=120),
    sort: Literal["priority", "updated", "created", "due"] | None = None,
    user: AuthUser = Depends(get_current_user),
    conn: sqlite3.Connection = Depends(get_db),
) -> list[ItemOut]:
    conditions = [
        """(
            i.owner_id = ?
            OR i.assignee_id = ?
            OR i.is_shared = 1
            OR EXISTS (
                SELECT 1 FROM item_shares s
                WHERE s.item_id = i.id AND s.user_id = ?
            )
        )"""
    ]
    params: list[object] = [user.id, user.id, user.id]

    if kind is not None:
        conditions.append("i.kind = ?")
        params.append(kind.value)

    if scope == "mine":
        conditions.append("i.owner_id = ?")
        params.append(user.id)
    elif scope == "assigned":
        conditions.append("i.assignee_id = ?")
        params.append(user.id)
    elif scope == "shared":
        conditions.append(
            "(i.is_shared = 1 OR EXISTS (SELECT 1 FROM item_shares s2 WHERE s2.item_id = i.id))"
        )

    if done is not None:
        conditions.append("i.done = ?")
        params.append(int(done))

    if status_filter is not None:
        conditions.append("i.status = ?")
        params.append(status_filter.value)

    if focus is not None:
        conditions.append("i.is_focus = ?")
        params.append(int(focus))

    if parked is not None:
        conditions.append("i.is_parked = ?")
        params.append(int(parked))

    if effort is not None:
        conditions.append("i.effort = ?")
        params.append(effort.value)

    if priority is not None:
        conditions.append("i.priority = ?")
        params.append(priority.value)

    if category_id is not None:
        conditions.append(
            "EXISTS (SELECT 1 FROM item_categories ic WHERE ic.item_id = i.id AND ic.category_id = ?)"
        )
        params.append(category_id)

    if q is not None and q.strip():
        needle = f"%{q.strip()}%"
        conditions.append("(i.title LIKE ? COLLATE NOCASE OR i.body LIKE ? COLLATE NOCASE)")
        params.extend([needle, needle])

    effective_sort = sort
    if effective_sort is None:
        effective_sort = "priority" if kind == ItemKind.TODO else "updated"

    if effective_sort == "priority":
        order_sql = f"i.done ASC, {PRIORITY_ORDER_SQL} DESC, i.updated_at DESC, i.id DESC"
    elif effective_sort == "due":
        order_sql = (
            "i.done ASC, CASE WHEN i.due_at IS NULL THEN 1 ELSE 0 END ASC, "
            "i.due_at ASC, i.updated_at DESC, i.id DESC"
        )
    elif effective_sort == "created":
        order_sql = "i.created_at DESC, i.id DESC"
    else:
        order_sql = "i.updated_at DESC, i.id DESC"

    sql = f"""
        SELECT i.*
        FROM items i
        WHERE {' AND '.join(conditions)}
        ORDER BY {order_sql}
    """
    rows = conn.execute(sql, params).fetchall()
    return hydrate_items(conn, rows, user)


@router.post("", response_model=ItemOut, status_code=status.HTTP_201_CREATED)
def create_item(
    payload: ItemCreateRequest,
    user: AuthUser = Depends(get_current_user),
    conn: sqlite3.Connection = Depends(get_db),
) -> ItemOut:
    if payload.client_uuid is not None:
        existing_row = conn.execute(
            "SELECT * FROM items WHERE owner_id = ? AND client_uuid = ?",
            (user.id, payload.client_uuid),
        ).fetchone()
        if existing_row is not None:
            return hydrate_items(conn, [existing_row], user)[0]

    assignee_id = payload.assignee_id
    if assignee_id is not None:
        validate_user_ids(conn, [assignee_id])

    shared_user_ids = [
        uid for uid in validate_user_ids(conn, payload.shared_user_ids) if uid != user.id
    ]
    category_ids = validate_category_ids(conn, payload.category_ids)

    now = utc_now_iso()
    is_todo = payload.kind == ItemKind.TODO
    if not is_todo:
        status_val = TodoStatus.OPEN.value
        done_flag = 0
    elif payload.status is not None:
        status_val = payload.status.value
        done_flag = int(payload.status == TodoStatus.DONE)
    else:
        done_flag = int(payload.done)
        status_val = TodoStatus.DONE.value if payload.done else TodoStatus.OPEN.value

    is_parked = bool(payload.is_parked) if is_todo else False
    is_focus = (bool(payload.is_focus) and not is_parked) if is_todo else False
    effort_val = payload.effort.value if payload.effort is not None else None
    due_at_val = payload.due_at if is_todo else None

    try:
        cur = conn.execute(
            """
            INSERT INTO items (
                kind, title, body, done, status, priority, is_shared, is_focus, is_parked, effort,
                due_at, owner_id, assignee_id, client_uuid, created_at, updated_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (
                payload.kind.value,
                payload.title,
                payload.body,
                done_flag,
                status_val,
                payload.priority.value,
                int(payload.is_shared),
                int(is_focus),
                int(is_parked),
                effort_val,
                due_at_val,
                user.id,
                assignee_id,
                payload.client_uuid,
                now,
                now,
            ),
        )
    except sqlite3.IntegrityError:
        if payload.client_uuid is not None:
            existing_row = conn.execute(
                "SELECT * FROM items WHERE owner_id = ? AND client_uuid = ?",
                (user.id, payload.client_uuid),
            ).fetchone()
            if existing_row is not None:
                return hydrate_items(conn, [existing_row], user)[0]
        raise
    item_id = int(cur.lastrowid)

    for uid in shared_user_ids:
        conn.execute(
            "INSERT OR IGNORE INTO item_shares (item_id, user_id) VALUES (?, ?)",
            (item_id, uid),
        )

    for cid in category_ids:
        conn.execute(
            "INSERT OR IGNORE INTO item_categories (item_id, category_id) VALUES (?, ?)",
            (item_id, cid),
        )

    if is_todo and payload.subtasks:
        _replace_subtasks(conn, item_id, payload.subtasks)

    conn.commit()
    row = conn.execute("SELECT * FROM items WHERE id = ?", (item_id,)).fetchone()
    assert row is not None
    return hydrate_items(conn, [row], user)[0]


@router.get("/{item_id}", response_model=ItemOut)
def get_item(
    item_id: int,
    user: AuthUser = Depends(get_current_user),
    conn: sqlite3.Connection = Depends(get_db),
) -> ItemOut:
    row = require_view_item(conn, item_id, user)
    return hydrate_items(conn, [row], user)[0]


@router.patch("/{item_id}", response_model=ItemOut)
def update_item(
    item_id: int,
    payload: ItemUpdateRequest,
    user: AuthUser = Depends(get_current_user),
    conn: sqlite3.Connection = Depends(get_db),
) -> ItemOut:
    existing = require_edit_item(conn, item_id, user)
    can_manage_sharing = int(existing["owner_id"]) == user.id or user.is_admin

    if (payload.is_shared is not None or payload.shared_user_ids is not None) and not can_manage_sharing:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Nur der Ersteller oder ein Administrator darf Freigaben ändern.",
        )

    new_kind = payload.kind.value if payload.kind is not None else str(existing["kind"])
    new_title = payload.title.strip() if payload.title is not None else str(existing["title"])
    if not new_title:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Titel darf nicht leer sein.",
        )
    new_body = payload.body if payload.body is not None else str(existing["body"])
    if new_kind == ItemKind.NOTE.value:
        new_done = 0
        new_status = TodoStatus.OPEN.value
    elif payload.status is not None:
        new_status = payload.status.value
        new_done = int(payload.status == TodoStatus.DONE)
    elif payload.done is not None:
        new_done = int(payload.done)
        new_status = TodoStatus.DONE.value if payload.done else TodoStatus.OPEN.value
    else:
        new_done = int(existing["done"])
        new_status = str(existing["status"])

    new_priority = (
        payload.priority.value if payload.priority is not None else str(existing["priority"])
    )
    new_is_shared = (
        int(payload.is_shared) if payload.is_shared is not None else int(existing["is_shared"])
    )

    is_todo = new_kind == ItemKind.TODO.value
    new_is_parked = bool(existing["is_parked"]) if payload.is_parked is None else payload.is_parked
    new_is_focus = bool(existing["is_focus"]) if payload.is_focus is None else payload.is_focus
    if not is_todo:
        new_is_parked = False
        new_is_focus = False
    elif payload.is_parked is True:
        new_is_focus = False
    elif payload.is_focus is True:
        new_is_parked = False

    if payload.clear_effort:
        new_effort = None
    elif payload.effort is not None:
        new_effort = payload.effort.value
    else:
        new_effort = existing["effort"]

    if not is_todo or payload.clear_due_at:
        new_due_at = None
    elif payload.due_at is not None:
        new_due_at = payload.due_at
    else:
        new_due_at = existing["due_at"]

    if payload.clear_assignee:
        new_assignee_id = None
    elif payload.assignee_id is not None:
        validate_user_ids(conn, [payload.assignee_id])
        new_assignee_id = payload.assignee_id
    else:
        new_assignee_id = (
            int(existing["assignee_id"]) if existing["assignee_id"] is not None else None
        )

    now = utc_now_iso()
    conn.execute(
        """
        UPDATE items
        SET kind = ?, title = ?, body = ?, done = ?, status = ?, priority = ?,
            is_shared = ?, is_focus = ?, is_parked = ?, effort = ?, due_at = ?,
            assignee_id = ?, updated_at = ?
        WHERE id = ?
        """,
        (
            new_kind,
            new_title,
            new_body,
            new_done,
            new_status,
            new_priority,
            new_is_shared,
            int(new_is_focus),
            int(new_is_parked),
            new_effort,
            new_due_at,
            new_assignee_id,
            now,
            item_id,
        ),
    )

    if not is_todo:
        conn.execute("DELETE FROM subtasks WHERE item_id = ?", (item_id,))
    elif payload.subtasks is not None:
        _replace_subtasks(conn, item_id, payload.subtasks)

    if payload.shared_user_ids is not None:
        owner_id = int(existing["owner_id"])
        validated_shares = [
            uid for uid in validate_user_ids(conn, payload.shared_user_ids) if uid != owner_id
        ]
        conn.execute("DELETE FROM item_shares WHERE item_id = ?", (item_id,))
        for uid in validated_shares:
            conn.execute(
                "INSERT OR IGNORE INTO item_shares (item_id, user_id) VALUES (?, ?)",
                (item_id, uid),
            )

    if payload.category_ids is not None:
        validated_cats = validate_category_ids(conn, payload.category_ids)
        conn.execute("DELETE FROM item_categories WHERE item_id = ?", (item_id,))
        for cid in validated_cats:
            conn.execute(
                "INSERT OR IGNORE INTO item_categories (item_id, category_id) VALUES (?, ?)",
                (item_id, cid),
            )

    conn.commit()
    updated = conn.execute("SELECT * FROM items WHERE id = ?", (item_id,)).fetchone()
    assert updated is not None
    return hydrate_items(conn, [updated], user)[0]


@router.delete("/{item_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_item(
    item_id: int,
    request: Request,
    user: AuthUser = Depends(get_current_user),
    conn: sqlite3.Connection = Depends(get_db),
) -> None:
    existing = require_view_item(conn, item_id, user)
    if int(existing["owner_id"]) != user.id and not user.is_admin:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Nur der Ersteller oder ein Administrator darf diesen Eintrag löschen.",
        )

    attachment_rows = conn.execute(
        "SELECT stored_name FROM attachments WHERE item_id = ?",
        (item_id,),
    ).fetchall()
    conn.execute("DELETE FROM items WHERE id = ?", (item_id,))
    conn.commit()

    uploads_dir: Path = request.app.state.settings.uploads_dir
    for row in attachment_rows:
        file_path = uploads_dir / str(row["stored_name"])
        if file_path.exists():
            file_path.unlink(missing_ok=True)
