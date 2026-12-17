from __future__ import annotations

from datetime import datetime
from enum import Enum

from pydantic import BaseModel, Field, field_validator


class ItemKind(str, Enum):
    NOTE = "note"
    TODO = "todo"


class Priority(str, Enum):
    URGENT = "urgent"
    HIGH = "high"
    MEDIUM = "medium"
    LOW = "low"


class TodoStatus(str, Enum):
    OPEN = "open"
    IN_PROGRESS = "in_progress"
    DONE = "done"


class EffortLevel(str, Enum):
    QUICK = "quick"
    DEEP = "deep"


class SubtaskInput(BaseModel):
    title: str = Field(min_length=1, max_length=200)
    done: bool = False

    @field_validator("title")
    @classmethod
    def clean_title(cls, value: str) -> str:
        cleaned = value.strip()
        if not cleaned:
            raise ValueError("Teilschritt darf nicht leer sein.")
        return cleaned


class SubtaskOut(BaseModel):
    id: int
    title: str
    done: bool
    position: int


class UserSummary(BaseModel):
    id: int
    username: str
    display_name: str


class UserOut(UserSummary):
    is_admin: bool
    is_active: bool
    created_at: str


class LoginRequest(BaseModel):
    username: str = Field(min_length=1, max_length=64)
    password: str = Field(min_length=1, max_length=256)


class LoginResponse(BaseModel):
    token: str
    user: UserOut


class ChangePasswordRequest(BaseModel):
    current_password: str = Field(min_length=1, max_length=256)
    new_password: str = Field(min_length=6, max_length=256)


class CreateUserRequest(BaseModel):
    username: str = Field(min_length=2, max_length=64)
    display_name: str = Field(min_length=1, max_length=80)
    password: str = Field(min_length=6, max_length=256)
    is_admin: bool = False

    @field_validator("username")
    @classmethod
    def validate_username(cls, value: str) -> str:
        cleaned = value.strip()
        if not cleaned or any(ch.isspace() for ch in cleaned):
            raise ValueError("Benutzername darf keine Leerzeichen enthalten.")
        return cleaned

    @field_validator("display_name")
    @classmethod
    def validate_display_name(cls, value: str) -> str:
        cleaned = value.strip()
        if not cleaned:
            raise ValueError("Anzeigename darf nicht leer sein.")
        return cleaned


class UpdateUserRequest(BaseModel):
    display_name: str | None = Field(default=None, min_length=1, max_length=80)
    is_admin: bool | None = None
    is_active: bool | None = None
    password: str | None = Field(default=None, min_length=6, max_length=256)


class CategoryCreateRequest(BaseModel):
    name: str = Field(min_length=1, max_length=50)
    color: str = Field(default="#2563eb", pattern=r"^#[0-9a-fA-F]{6}$")

    @field_validator("name")
    @classmethod
    def clean_name(cls, value: str) -> str:
        cleaned = value.strip()
        if not cleaned:
            raise ValueError("Kategoriename darf nicht leer sein.")
        return cleaned


class CategoryUpdateRequest(BaseModel):
    name: str | None = Field(default=None, min_length=1, max_length=50)
    color: str | None = Field(default=None, pattern=r"^#[0-9a-fA-F]{6}$")


class CategoryOut(BaseModel):
    id: int
    name: str
    color: str
    created_at: str


class AttachmentOut(BaseModel):
    id: int
    item_id: int
    original_name: str
    mime_type: str
    size_bytes: int
    url: str
    created_at: str


def _normalize_due_at(value: str | None) -> str | None:
    if value is None:
        return None
    cleaned = value.strip()
    if not cleaned:
        return None
    iso = cleaned[:-1] + "+00:00" if cleaned.endswith("Z") else cleaned
    try:
        parsed = datetime.fromisoformat(iso)
    except ValueError as exc:
        raise ValueError("Ungültiges Datumsformat für Fälligkeit (ISO-8601 erwartet).") from exc
    return parsed.isoformat()


class ItemCreateRequest(BaseModel):
    kind: ItemKind
    title: str = Field(min_length=1, max_length=200)
    body: str = Field(default="", max_length=20000)
    done: bool = False
    status: TodoStatus | None = None
    priority: Priority = Priority.MEDIUM
    is_shared: bool = False
    is_focus: bool = False
    is_parked: bool = False
    effort: EffortLevel | None = None
    due_at: str | None = Field(default=None, max_length=64)
    assignee_id: int | None = None
    shared_user_ids: list[int] = Field(default_factory=list)
    category_ids: list[int] = Field(default_factory=list)
    subtasks: list[SubtaskInput] = Field(default_factory=list)
    client_uuid: str | None = Field(default=None, max_length=64)

    @field_validator("due_at")
    @classmethod
    def validate_due_at(cls, value: str | None) -> str | None:
        return _normalize_due_at(value)

    @field_validator("client_uuid")
    @classmethod
    def clean_client_uuid(cls, value: str | None) -> str | None:
        if value is None:
            return None
        cleaned = value.strip()
        return cleaned or None

    @field_validator("title")
    @classmethod
    def clean_title(cls, value: str) -> str:
        cleaned = value.strip()
        if not cleaned:
            raise ValueError("Titel darf nicht leer sein.")
        return cleaned


class ItemUpdateRequest(BaseModel):
    kind: ItemKind | None = None
    title: str | None = Field(default=None, min_length=1, max_length=200)
    body: str | None = Field(default=None, max_length=20000)
    done: bool | None = None
    status: TodoStatus | None = None
    priority: Priority | None = None
    is_shared: bool | None = None
    is_focus: bool | None = None
    is_parked: bool | None = None
    effort: EffortLevel | None = None
    clear_effort: bool = False
    due_at: str | None = Field(default=None, max_length=64)
    clear_due_at: bool = False
    assignee_id: int | None = None
    clear_assignee: bool = False
    shared_user_ids: list[int] | None = None
    category_ids: list[int] | None = None
    subtasks: list[SubtaskInput] | None = None

    @field_validator("due_at")
    @classmethod
    def validate_due_at(cls, value: str | None) -> str | None:
        return _normalize_due_at(value)


class ItemOut(BaseModel):
    id: int
    kind: ItemKind
    title: str
    body: str
    done: bool
    status: TodoStatus = TodoStatus.OPEN
    priority: Priority
    is_shared: bool
    is_focus: bool
    is_parked: bool
    effort: EffortLevel | None
    due_at: str | None = None
    owner: UserSummary
    assignee: UserSummary | None
    shared_users: list[UserSummary]
    categories: list[CategoryOut]
    attachments: list[AttachmentOut]
    subtasks: list[SubtaskOut]
    detected_urls: list[str]
    can_manage_sharing: bool
    client_uuid: str | None = None
    created_at: str
    updated_at: str
