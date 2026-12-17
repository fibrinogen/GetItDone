from __future__ import annotations

import sys
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.config import Settings
from app.main import create_app

PNG_1X1 = (
    b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR\x00\x00\x00\x01\x00\x00\x00\x01"
    b"\x08\x06\x00\x00\x00\x1f\x15c4\x00\x00\x00\rIDATx\x9cc`\x00\x00\x00"
    b"\x02\x00\x01H\xaf\xa4q\x00\x00\x00\x00IEND\xaeB`\x82"
)


@pytest.fixture()
def client(tmp_path: Path) -> TestClient:
    uploads_dir = tmp_path / "uploads"
    uploads_dir.mkdir(parents=True, exist_ok=True)
    settings = Settings(
        data_dir=tmp_path,
        db_path=tmp_path / "test.db",
        uploads_dir=uploads_dir,
        secret_key="test-secret-key-not-for-production",
        admin_username="admin",
        admin_password="admin-password-123",
        admin_display_name="Admin",
        max_upload_bytes=1024 * 1024,
        token_ttl_seconds=3600,
    )
    app = create_app(settings)
    with TestClient(app) as test_client:
        yield test_client


def _auth_header(token: str) -> dict[str, str]:
    return {"Authorization": f"Bearer {token}"}


def _login(client: TestClient, username: str, password: str) -> tuple[str, dict]:
    res = client.post("/api/auth/login", json={"username": username, "password": password})
    assert res.status_code == 200, res.text
    data = res.json()
    return data["token"], data["user"]


def test_admin_creates_users_and_non_admin_is_blocked(client: TestClient) -> None:
    admin_token, _ = _login(client, "admin", "admin-password-123")

    res = client.post(
        "/api/admin/users",
        headers=_auth_header(admin_token),
        json={
            "username": "alice",
            "display_name": "Alice",
            "password": "alice-password",
            "is_admin": False,
        },
    )
    assert res.status_code == 201, res.text
    alice = res.json()
    assert alice["username"] == "alice"
    assert alice["is_admin"] is False

    alice_token, _ = _login(client, "alice", "alice-password")
    forbidden = client.post(
        "/api/admin/users",
        headers=_auth_header(alice_token),
        json={
            "username": "bob",
            "display_name": "Bob",
            "password": "bob-password",
        },
    )
    assert forbidden.status_code == 403


def test_private_shared_assigned_and_priority_sorting(client: TestClient) -> None:
    admin_token, _ = _login(client, "admin", "admin-password-123")
    alice = client.post(
        "/api/admin/users",
        headers=_auth_header(admin_token),
        json={"username": "alice", "display_name": "Alice", "password": "password1"},
    ).json()
    bob = client.post(
        "/api/admin/users",
        headers=_auth_header(admin_token),
        json={"username": "bob", "display_name": "Bob", "password": "password2"},
    ).json()

    alice_token, _ = _login(client, "alice", "password1")
    bob_token, _ = _login(client, "bob", "password2")

    # Alice creates a private todo (low), a shared todo (urgent), and an assigned todo for Bob (high)
    priv = client.post(
        "/api/items",
        headers=_auth_header(alice_token),
        json={
            "kind": "todo",
            "title": "Privates Todo",
            "body": "Geheim https://example.com/private.",
            "priority": "low",
        },
    ).json()
    assert priv["detected_urls"] == ["https://example.com/private"]

    shared = client.post(
        "/api/items",
        headers=_auth_header(alice_token),
        json={
            "kind": "todo",
            "title": "Gemeinsamer Einkauf",
            "body": "Siehe https://shop.example.org/list",
            "priority": "urgent",
            "is_shared": True,
        },
    ).json()

    assigned = client.post(
        "/api/items",
        headers=_auth_header(alice_token),
        json={
            "kind": "todo",
            "title": "Aufgabe für Bob",
            "priority": "high",
            "assignee_id": bob["id"],
        },
    ).json()

    # Bob sees shared + assigned, sorted by priority (urgent -> high), NOT Alice's private todo
    bob_todos = client.get(
        "/api/items?kind=todo&sort=priority",
        headers=_auth_header(bob_token),
    ).json()
    assert [t["id"] for t in bob_todos] == [shared["id"], assigned["id"]]

    # Bob cannot read Alice's private item
    assert (
        client.get(f"/api/items/{priv['id']}", headers=_auth_header(bob_token)).status_code
        == 403
    )

    # Bob can mark his assigned todo as done, which moves it after open todos
    done_res = client.patch(
        f"/api/items/{assigned['id']}",
        headers=_auth_header(bob_token),
        json={"done": True},
    )
    assert done_res.status_code == 200
    assert done_res.json()["done"] is True

    # Bob cannot change sharing settings on Alice's item
    share_forbidden = client.patch(
        f"/api/items/{assigned['id']}",
        headers=_auth_header(bob_token),
        json={"is_shared": True},
    )
    assert share_forbidden.status_code == 403


def test_categories_and_image_upload_permissions(client: TestClient) -> None:
    admin_token, _ = _login(client, "admin", "admin-password-123")
    client.post(
        "/api/admin/users",
        headers=_auth_header(admin_token),
        json={"username": "alice", "display_name": "Alice", "password": "password1"},
    )
    client.post(
        "/api/admin/users",
        headers=_auth_header(admin_token),
        json={"username": "bob", "display_name": "Bob", "password": "password2"},
    )
    alice_token, _ = _login(client, "alice", "password1")
    bob_token, _ = _login(client, "bob", "password2")

    cat = client.post(
        "/api/categories",
        headers=_auth_header(alice_token),
        json={"name": "Haushalt", "color": "#10b981"},
    ).json()

    note = client.post(
        "/api/items",
        headers=_auth_header(alice_token),
        json={
            "kind": "note",
            "title": "Zählerstand Notiz",
            "body": "Reintext **keine formatierung**",
            "category_ids": [cat["id"]],
        },
    ).json()

    filtered = client.get(
        f"/api/items?kind=note&category_id={cat['id']}",
        headers=_auth_header(alice_token),
    ).json()
    assert len(filtered) == 1
    assert filtered[0]["categories"][0]["name"] == "Haushalt"

    # Reject non-image upload
    bad_upload = client.post(
        f"/api/items/{note['id']}/images",
        headers=_auth_header(alice_token),
        files={"file": ("evil.svg", b"<svg></svg>", "image/svg+xml")},
    )
    assert bad_upload.status_code == 400

    # Valid PNG upload
    good_upload = client.post(
        f"/api/items/{note['id']}/images",
        headers=_auth_header(alice_token),
        files={"file": ("meter.png", PNG_1X1, "image/png")},
    )
    assert good_upload.status_code == 201
    att = good_upload.json()

    # Alice can fetch image; Bob cannot
    img_ok = client.get(att["url"], headers=_auth_header(alice_token))
    assert img_ok.status_code == 200
    assert img_ok.content == PNG_1X1

    img_forbidden = client.get(att["url"], headers=_auth_header(bob_token))
    assert img_forbidden.status_code == 403

    # Delete image
    del_res = client.delete(f"/api/images/{att['id']}", headers=_auth_header(alice_token))
    assert del_res.status_code == 204
    assert client.get(att["url"], headers=_auth_header(alice_token)).status_code == 404


def test_user_deactivation_invalidates_token(client: TestClient) -> None:
    admin_token, _ = _login(client, "admin", "admin-password-123")
    bob = client.post(
        "/api/admin/users",
        headers=_auth_header(admin_token),
        json={"username": "bob", "display_name": "Bob", "password": "password2"},
    ).json()
    bob_token, _ = _login(client, "bob", "password2")

    assert client.get("/api/auth/me", headers=_auth_header(bob_token)).status_code == 200

    patch_res = client.patch(
        f"/api/admin/users/{bob['id']}",
        headers=_auth_header(admin_token),
        json={"is_active": False},
    )
    assert patch_res.status_code == 200
    assert client.get("/api/auth/me", headers=_auth_header(bob_token)).status_code == 401


def test_create_item_client_uuid_is_idempotent_per_owner(client: TestClient) -> None:
    admin_token, _ = _login(client, "admin", "admin-password-123")
    client.post(
        "/api/admin/users",
        headers=_auth_header(admin_token),
        json={"username": "alice", "display_name": "Alice", "password": "password1"},
    )
    alice_token, _ = _login(client, "alice", "password1")

    payload = {
        "kind": "todo",
        "title": "Offline erstelltes Todo",
        "priority": "high",
        "client_uuid": "offline-uuid-123",
    }
    first = client.post("/api/items", headers=_auth_header(alice_token), json=payload)
    second = client.post("/api/items", headers=_auth_header(alice_token), json=payload)
    assert first.status_code == 201
    assert second.status_code == 201
    assert first.json()["id"] == second.json()["id"]

    # Another user using the same client_uuid gets their own item
    other = client.post("/api/items", headers=_auth_header(admin_token), json=payload)
    assert other.status_code == 201
    assert other.json()["id"] != first.json()["id"]


def test_refresh_token_extends_session(client: TestClient) -> None:
    admin_token, _ = _login(client, "admin", "admin-password-123")
    res = client.post("/api/auth/refresh", headers=_auth_header(admin_token))
    assert res.status_code == 200
    data = res.json()
    assert data["user"]["username"] == "admin"
    assert isinstance(data["token"], str) and len(data["token"]) > 10
    assert (
        client.get("/api/auth/me", headers=_auth_header(data["token"])).status_code == 200
    )


def test_focus_parked_effort_and_subtasks(client: TestClient) -> None:
    admin_token, _ = _login(client, "admin", "admin-password-123")

    focus_todo = client.post(
        "/api/items",
        headers=_auth_header(admin_token),
        json={
            "kind": "todo",
            "title": "Steuererklärung starten",
            "priority": "high",
            "is_focus": True,
            "effort": "deep",
            "subtasks": [
                {"title": "Belege sammeln", "done": True},
                {"title": "Formular öffnen", "done": False},
            ],
        },
    ).json()
    assert focus_todo["is_focus"] is True
    assert focus_todo["is_parked"] is False
    assert focus_todo["effort"] == "deep"
    assert [s["title"] for s in focus_todo["subtasks"]] == [
        "Belege sammeln",
        "Formular öffnen",
    ]
    assert [s["done"] for s in focus_todo["subtasks"]] == [True, False]

    parked_todo = client.post(
        "/api/items",
        headers=_auth_header(admin_token),
        json={
            "kind": "todo",
            "title": "Keller irgendwann streichen",
            "is_focus": True,
            "is_parked": True,
            "effort": "quick",
        },
    ).json()
    # Parking overrides focus so parked items never clutter Heute
    assert parked_todo["is_parked"] is True
    assert parked_todo["is_focus"] is False

    # Filter focus=true, parked=false, effort=quick
    focus_list = client.get(
        "/api/items?kind=todo&focus=true&done=false",
        headers=_auth_header(admin_token),
    ).json()
    assert [i["id"] for i in focus_list] == [focus_todo["id"]]

    parked_list = client.get(
        "/api/items?kind=todo&parked=true",
        headers=_auth_header(admin_token),
    ).json()
    assert [i["id"] for i in parked_list] == [parked_todo["id"]]

    quick_list = client.get(
        "/api/items?kind=todo&effort=quick",
        headers=_auth_header(admin_token),
    ).json()
    assert [i["id"] for i in quick_list] == [parked_todo["id"]]

    # Unpark via is_focus=True and clear effort + update subtasks
    updated = client.patch(
        f"/api/items/{parked_todo['id']}",
        headers=_auth_header(admin_token),
        json={
            "is_focus": True,
            "clear_effort": True,
            "subtasks": [{"title": "Farbe kaufen", "done": False}],
        },
    ).json()
    assert updated["is_focus"] is True
    assert updated["is_parked"] is False
    assert updated["effort"] is None
    assert len(updated["subtasks"]) == 1
    assert updated["subtasks"][0]["title"] == "Farbe kaufen"


def test_due_at_validation_and_sorting(client: TestClient) -> None:
    admin_token, _ = _login(client, "admin", "admin-password-123")

    invalid = client.post(
        "/api/items",
        headers=_auth_header(admin_token),
        json={"kind": "todo", "title": "Kaputtes Datum", "due_at": "not-a-date"},
    )
    assert invalid.status_code == 422

    later = client.post(
        "/api/items",
        headers=_auth_header(admin_token),
        json={
            "kind": "todo",
            "title": "Später",
            "due_at": "2026-12-20T10:00:00+00:00",
        },
    ).json()
    sooner = client.post(
        "/api/items",
        headers=_auth_header(admin_token),
        json={
            "kind": "todo",
            "title": "Früher",
            "due_at": "2026-12-17T08:00:00+00:00",
        },
    ).json()
    no_due = client.post(
        "/api/items",
        headers=_auth_header(admin_token),
        json={"kind": "todo", "title": "Ohne Termin"},
    ).json()

    sorted_items = client.get(
        "/api/items?kind=todo&sort=due",
        headers=_auth_header(admin_token),
    ).json()
    assert [i["id"] for i in sorted_items] == [sooner["id"], later["id"], no_due["id"]]

    cleared = client.patch(
        f"/api/items/{sooner['id']}",
        headers=_auth_header(admin_token),
        json={"clear_due_at": True},
    ).json()
    assert cleared["due_at"] is None


def test_todo_in_progress_status(client: TestClient) -> None:
    admin_token, _ = _login(client, "admin", "admin-password-123")

    created = client.post(
        "/api/items",
        headers=_auth_header(admin_token),
        json={"kind": "todo", "title": "Steuer prüfen", "status": "in_progress"},
    ).json()
    assert created["status"] == "in_progress"
    assert created["done"] is False

    in_prog = client.get(
        "/api/items?kind=todo&status=in_progress",
        headers=_auth_header(admin_token),
    ).json()
    assert [i["id"] for i in in_prog] == [created["id"]]

    finished = client.patch(
        f"/api/items/{created['id']}",
        headers=_auth_header(admin_token),
        json={"status": "done"},
    ).json()
    assert finished["status"] == "done"
    assert finished["done"] is True
