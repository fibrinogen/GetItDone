from __future__ import annotations

import sqlite3
from collections.abc import Iterator
from datetime import datetime, timezone
from pathlib import Path

from fastapi import Request

SCHEMA_SQL = """
CREATE TABLE IF NOT EXISTS users (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    username TEXT NOT NULL UNIQUE COLLATE NOCASE,
    display_name TEXT NOT NULL,
    password_hash TEXT NOT NULL,
    is_admin INTEGER NOT NULL DEFAULT 0,
    is_active INTEGER NOT NULL DEFAULT 1,
    token_version INTEGER NOT NULL DEFAULT 1,
    created_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS categories (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL UNIQUE COLLATE NOCASE,
    color TEXT NOT NULL DEFAULT '#2563eb',
    created_by INTEGER REFERENCES users(id) ON DELETE SET NULL,
    created_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS items (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    kind TEXT NOT NULL CHECK(kind IN ('note', 'todo')),
    title TEXT NOT NULL,
    body TEXT NOT NULL DEFAULT '',
    done INTEGER NOT NULL DEFAULT 0,
    status TEXT NOT NULL DEFAULT 'open' CHECK(status IN ('open', 'in_progress', 'done')),
    priority TEXT NOT NULL DEFAULT 'medium' CHECK(priority IN ('urgent', 'high', 'medium', 'low')),
    is_shared INTEGER NOT NULL DEFAULT 0,
    is_focus INTEGER NOT NULL DEFAULT 0,
    is_parked INTEGER NOT NULL DEFAULT 0,
    effort TEXT CHECK(effort IN ('quick', 'deep')),
    due_at TEXT,
    owner_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    assignee_id INTEGER REFERENCES users(id) ON DELETE SET NULL,
    client_uuid TEXT,
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS item_shares (
    item_id INTEGER NOT NULL REFERENCES items(id) ON DELETE CASCADE,
    user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    PRIMARY KEY (item_id, user_id)
);

CREATE TABLE IF NOT EXISTS item_categories (
    item_id INTEGER NOT NULL REFERENCES items(id) ON DELETE CASCADE,
    category_id INTEGER NOT NULL REFERENCES categories(id) ON DELETE CASCADE,
    PRIMARY KEY (item_id, category_id)
);

CREATE TABLE IF NOT EXISTS attachments (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    item_id INTEGER NOT NULL REFERENCES items(id) ON DELETE CASCADE,
    stored_name TEXT NOT NULL UNIQUE,
    original_name TEXT NOT NULL,
    mime_type TEXT NOT NULL,
    size_bytes INTEGER NOT NULL,
    created_by INTEGER REFERENCES users(id) ON DELETE SET NULL,
    created_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS subtasks (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    item_id INTEGER NOT NULL REFERENCES items(id) ON DELETE CASCADE,
    title TEXT NOT NULL,
    done INTEGER NOT NULL DEFAULT 0,
    position INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_items_kind_done ON items(kind, done);
CREATE INDEX IF NOT EXISTS idx_items_owner ON items(owner_id);
CREATE INDEX IF NOT EXISTS idx_items_assignee ON items(assignee_id);
CREATE INDEX IF NOT EXISTS idx_attachments_item ON attachments(item_id);
CREATE INDEX IF NOT EXISTS idx_subtasks_item ON subtasks(item_id, position);
CREATE UNIQUE INDEX IF NOT EXISTS idx_items_owner_client_uuid
    ON items(owner_id, client_uuid) WHERE client_uuid IS NOT NULL;
"""

STARTER_CATEGORIES: list[tuple[str, str]] = [
    ("Arbeit", "#2563eb"),
    ("Privat", "#16a34a"),
    ("Einkauf", "#d97706"),
]


def utc_now_iso() -> str:
    return datetime.now(timezone.utc).replace(microsecond=0).isoformat()


def open_connection(db_path: Path) -> sqlite3.Connection:
    conn = sqlite3.connect(db_path, check_same_thread=False)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA foreign_keys = ON;")
    conn.execute("PRAGMA journal_mode = WAL;")
    return conn


def init_db(db_path: Path) -> None:
    with open_connection(db_path) as conn:
        conn.executescript(SCHEMA_SQL)
        cols = {row["name"] for row in conn.execute("PRAGMA table_info(items)").fetchall()}
        if "client_uuid" not in cols:
            conn.execute("ALTER TABLE items ADD COLUMN client_uuid TEXT")
            conn.execute(
                """
                CREATE UNIQUE INDEX IF NOT EXISTS idx_items_owner_client_uuid
                ON items(owner_id, client_uuid) WHERE client_uuid IS NOT NULL
                """
            )
        if "is_focus" not in cols:
            conn.execute("ALTER TABLE items ADD COLUMN is_focus INTEGER NOT NULL DEFAULT 0")
        if "is_parked" not in cols:
            conn.execute("ALTER TABLE items ADD COLUMN is_parked INTEGER NOT NULL DEFAULT 0")
        if "effort" not in cols:
            conn.execute(
                "ALTER TABLE items ADD COLUMN effort TEXT CHECK(effort IN ('quick', 'deep'))"
            )
        if "due_at" not in cols:
            conn.execute("ALTER TABLE items ADD COLUMN due_at TEXT")
        if "status" not in cols:
            conn.execute(
                "ALTER TABLE items ADD COLUMN status TEXT NOT NULL DEFAULT 'open'"
            )
            conn.execute(
                "UPDATE items SET status = CASE WHEN done = 1 THEN 'done' ELSE 'open' END"
            )
        cat_count = conn.execute("SELECT COUNT(*) FROM categories").fetchone()[0]
        user_count = conn.execute("SELECT COUNT(*) FROM users").fetchone()[0]
        if user_count == 0 and cat_count == 0:
            now = utc_now_iso()
            for name, color in STARTER_CATEGORIES:
                conn.execute(
                    "INSERT INTO categories (name, color, created_by, created_at) VALUES (?, ?, NULL, ?)",
                    (name, color, now),
                )
        conn.commit()


def get_db(request: Request) -> Iterator[sqlite3.Connection]:
    conn = open_connection(request.app.state.settings.db_path)
    try:
        yield conn
    finally:
        conn.close()
