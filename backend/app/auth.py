from __future__ import annotations

import base64
import hashlib
import hmac
import json
import os
import sqlite3
import time
from dataclasses import dataclass

from fastapi import Cookie, Depends, Header, HTTPException, Request, status

from app.db import get_db

PBKDF2_ITERATIONS = 200_000
SESSION_COOKIE_NAME = "getitdone_session"


@dataclass(frozen=True)
class AuthUser:
    id: int
    username: str
    display_name: str
    is_admin: bool
    is_active: bool
    token_version: int


def hash_password(password: str) -> str:
    salt = os.urandom(16)
    digest = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, PBKDF2_ITERATIONS)
    return f"pbkdf2_sha256${PBKDF2_ITERATIONS}${salt.hex()}${digest.hex()}"


def verify_password(password: str, stored_hash: str) -> bool:
    try:
        scheme, iter_str, salt_hex, hash_hex = stored_hash.split("$", 3)
        if scheme != "pbkdf2_sha256":
            return False
        iterations = int(iter_str)
        salt = bytes.fromhex(salt_hex)
        expected = bytes.fromhex(hash_hex)
    except (ValueError, TypeError):
        return False

    candidate = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, iterations)
    return hmac.compare_digest(candidate, expected)


def _b64url_encode(raw: bytes) -> str:
    return base64.urlsafe_b64encode(raw).rstrip(b"=").decode("ascii")


def _b64url_decode(data: str) -> bytes:
    padding = "=" * (-len(data) % 4)
    return base64.urlsafe_b64decode((data + padding).encode("ascii"))


def create_access_token(
    user_id: int,
    token_version: int,
    secret: str,
    ttl_seconds: int,
) -> str:
    payload = {
        "uid": user_id,
        "ver": token_version,
        "exp": int(time.time()) + ttl_seconds,
    }
    payload_b64 = _b64url_encode(json.dumps(payload, separators=(",", ":")).encode("utf-8"))
    sig = hmac.new(secret.encode("utf-8"), payload_b64.encode("ascii"), hashlib.sha256).digest()
    return f"{payload_b64}.{_b64url_encode(sig)}"


def decode_access_token(token: str, secret: str) -> tuple[int, int] | None:
    try:
        payload_b64, sig_b64 = token.split(".", 1)
    except ValueError:
        return None

    expected_sig = hmac.new(
        secret.encode("utf-8"), payload_b64.encode("ascii"), hashlib.sha256
    ).digest()
    try:
        provided_sig = _b64url_decode(sig_b64)
    except Exception:
        return None

    if not hmac.compare_digest(expected_sig, provided_sig):
        return None

    try:
        payload = json.loads(_b64url_decode(payload_b64).decode("utf-8"))
        uid = int(payload["uid"])
        ver = int(payload["ver"])
        exp = int(payload["exp"])
    except (ValueError, KeyError, TypeError, json.JSONDecodeError):
        return None

    if exp < int(time.time()):
        return None
    return uid, ver


def _resolve_user_from_token(
    token: str | None,
    secret: str,
    conn: sqlite3.Connection,
) -> AuthUser:
    if not token:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Anmeldung erforderlich.",
        )

    decoded = decode_access_token(token, secret)
    if decoded is None:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Ungültiges oder abgelaufenes Token.",
        )

    user_id, token_version = decoded
    row = conn.execute(
        """
        SELECT id, username, display_name, is_admin, is_active, token_version
        FROM users
        WHERE id = ?
        """,
        (user_id,),
    ).fetchone()

    if (
        row is None
        or not bool(row["is_active"])
        or int(row["token_version"]) != token_version
    ):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Benutzerkonto ist inaktiv oder Sitzung ungültig.",
        )

    return AuthUser(
        id=int(row["id"]),
        username=str(row["username"]),
        display_name=str(row["display_name"]),
        is_admin=bool(row["is_admin"]),
        is_active=bool(row["is_active"]),
        token_version=int(row["token_version"]),
    )


def _extract_bearer(authorization: str | None) -> str | None:
    if not authorization:
        return None
    parts = authorization.split(" ", 1)
    if len(parts) == 2 and parts[0].lower() == "bearer":
        return parts[1].strip()
    return None


def get_current_user(
    request: Request,
    authorization: str | None = Header(default=None),
    conn: sqlite3.Connection = Depends(get_db),
) -> AuthUser:
    token = _extract_bearer(authorization)
    return _resolve_user_from_token(token, request.app.state.settings.secret_key, conn)


def get_current_user_for_media(
    request: Request,
    authorization: str | None = Header(default=None),
    session_cookie: str | None = Cookie(default=None, alias=SESSION_COOKIE_NAME),
    conn: sqlite3.Connection = Depends(get_db),
) -> AuthUser:
    token = _extract_bearer(authorization) or session_cookie
    return _resolve_user_from_token(token, request.app.state.settings.secret_key, conn)


def require_admin(user: AuthUser = Depends(get_current_user)) -> AuthUser:
    if not user.is_admin:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Nur Administratoren dürfen diese Aktion ausführen.",
        )
    return user
