from __future__ import annotations

import sqlite3

from fastapi import APIRouter, Depends, HTTPException, Request, Response, status

from app.auth import (
    SESSION_COOKIE_NAME,
    AuthUser,
    create_access_token,
    get_current_user,
    hash_password,
    verify_password,
)
from app.db import get_db
from app.models import (
    ChangePasswordRequest,
    LoginRequest,
    LoginResponse,
    UserOut,
    UserSummary,
)

router = APIRouter(prefix="/api", tags=["auth"])


def _row_to_user_out(row: sqlite3.Row) -> UserOut:
    return UserOut(
        id=int(row["id"]),
        username=str(row["username"]),
        display_name=str(row["display_name"]),
        is_admin=bool(row["is_admin"]),
        is_active=bool(row["is_active"]),
        created_at=str(row["created_at"]),
    )


@router.post("/auth/login", response_model=LoginResponse)
def login(
    payload: LoginRequest,
    request: Request,
    response: Response,
    conn: sqlite3.Connection = Depends(get_db),
) -> LoginResponse:
    row = conn.execute(
        """
        SELECT id, username, display_name, password_hash, is_admin, is_active, token_version, created_at
        FROM users
        WHERE username = ?
        """,
        (payload.username.strip(),),
    ).fetchone()

    if row is None or not verify_password(payload.password, str(row["password_hash"])):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Benutzername oder Passwort ist falsch.",
        )

    if not bool(row["is_active"]):
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Dieses Benutzerkonto ist deaktiviert.",
        )

    settings = request.app.state.settings
    token = create_access_token(
        user_id=int(row["id"]),
        token_version=int(row["token_version"]),
        secret=settings.secret_key,
        ttl_seconds=settings.token_ttl_seconds,
    )

    response.set_cookie(
        key=SESSION_COOKIE_NAME,
        value=token,
        max_age=settings.token_ttl_seconds,
        httponly=True,
        samesite="lax",
    )

    return LoginResponse(token=token, user=_row_to_user_out(row))


@router.post("/auth/logout", status_code=status.HTTP_204_NO_CONTENT)
def logout(response: Response) -> None:
    response.delete_cookie(key=SESSION_COOKIE_NAME, samesite="lax")


@router.get("/auth/me", response_model=UserOut)
def me(
    user: AuthUser = Depends(get_current_user),
    conn: sqlite3.Connection = Depends(get_db),
) -> UserOut:
    row = conn.execute(
        "SELECT id, username, display_name, is_admin, is_active, created_at FROM users WHERE id = ?",
        (user.id,),
    ).fetchone()
    if row is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Benutzer nicht gefunden.")
    return _row_to_user_out(row)


@router.post("/auth/refresh", response_model=LoginResponse)
def refresh_token(
    request: Request,
    response: Response,
    user: AuthUser = Depends(get_current_user),
    conn: sqlite3.Connection = Depends(get_db),
) -> LoginResponse:
    row = conn.execute(
        "SELECT id, username, display_name, is_admin, is_active, token_version, created_at FROM users WHERE id = ?",
        (user.id,),
    ).fetchone()
    if row is None or not bool(row["is_active"]):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Benutzerkonto ist inaktiv.",
        )

    settings = request.app.state.settings
    token = create_access_token(
        user_id=int(row["id"]),
        token_version=int(row["token_version"]),
        secret=settings.secret_key,
        ttl_seconds=settings.token_ttl_seconds,
    )
    response.set_cookie(
        key=SESSION_COOKIE_NAME,
        value=token,
        max_age=settings.token_ttl_seconds,
        httponly=True,
        samesite="lax",
    )
    return LoginResponse(token=token, user=_row_to_user_out(row))


@router.post("/auth/password", status_code=status.HTTP_204_NO_CONTENT)
def change_password(
    payload: ChangePasswordRequest,
    user: AuthUser = Depends(get_current_user),
    conn: sqlite3.Connection = Depends(get_db),
) -> None:
    row = conn.execute(
        "SELECT password_hash FROM users WHERE id = ?",
        (user.id,),
    ).fetchone()
    if row is None or not verify_password(payload.current_password, str(row["password_hash"])):
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Das aktuelle Passwort stimmt nicht.",
        )

    new_hash = hash_password(payload.new_password)
    conn.execute(
        "UPDATE users SET password_hash = ? WHERE id = ?",
        (new_hash, user.id),
    )
    conn.commit()


@router.get("/users", response_model=list[UserSummary])
def list_active_users(
    _: AuthUser = Depends(get_current_user),
    conn: sqlite3.Connection = Depends(get_db),
) -> list[UserSummary]:
    rows = conn.execute(
        """
        SELECT id, username, display_name
        FROM users
        WHERE is_active = 1
        ORDER BY display_name COLLATE NOCASE ASC
        """
    ).fetchall()
    return [
        UserSummary(
            id=int(row["id"]),
            username=str(row["username"]),
            display_name=str(row["display_name"]),
        )
        for row in rows
    ]
