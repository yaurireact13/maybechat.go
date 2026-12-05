"""Contraseñas (Argon2id), sesiones de servidor, bloqueo por intentos fallidos y auditoría."""
from __future__ import annotations

import hashlib
import secrets
import time
from dataclasses import dataclass

from argon2 import PasswordHasher
from argon2.exceptions import InvalidHashError, VerificationError, VerifyMismatchError

from .config import Settings
from .db import Database

SESSION_COOKIE = "fid_session"
CSRF_HEADER = "x-faceid-request"

# Parámetros RFC 9106 (perfil de memoria baja): Argon2id, t=3, m=64 MiB, p=4.
_hasher = PasswordHasher(time_cost=3, memory_cost=65536, parallelism=4, hash_len=32, salt_len=16)
# Hash ficticio para igualar tiempos cuando no hay usuario.
_DUMMY_HASH = _hasher.hash(secrets.token_hex(16))

PASSWORD_MIN = 8
PASSWORD_MAX = 128


def hash_password(password: str) -> str:
    return _hasher.hash(password)


def verify_password(stored_hash: str | None, password: str) -> bool:
    try:
        return _hasher.verify(stored_hash or _DUMMY_HASH, password) and stored_hash is not None
    except (VerifyMismatchError, VerificationError, InvalidHashError):
        return False


def needs_rehash(stored_hash: str) -> bool:
    return _hasher.check_needs_rehash(stored_hash)


def validate_new_password(password: str) -> str | None:
    if len(password) < PASSWORD_MIN:
        return f"La contraseña debe tener al menos {PASSWORD_MIN} caracteres."
    if len(password) > PASSWORD_MAX:
        return f"La contraseña no puede superar {PASSWORD_MAX} caracteres."
    if password.strip() != password or not password.strip():
        return "La contraseña no puede empezar ni terminar con espacios."
    return None


def _token_hash(token: str) -> str:
    return hashlib.sha256(token.encode()).hexdigest()


@dataclass
class SessionInfo:
    user_id: int
    token_hash: str
    created_at: float
    method: str


class Security:
    def __init__(self, db: Database, settings: Settings):
        self.db = db
        self.s = settings

    # ------------------------------------------------------------------ sesiones
    def create_session(self, user_id: int, ip: str, user_agent: str, method: str) -> str:
        token = secrets.token_urlsafe(32)
        now = time.time()
        with self.db.write() as con:
            con.execute("DELETE FROM sessions WHERE expires_at < ?", (now,))
            con.execute(
                "INSERT INTO sessions VALUES (?,?,?,?,?,?,?,?)",
                (_token_hash(token), user_id, now, now, now + self.s.session_max_hours * 3600,
                 ip, user_agent[:300], method),
            )
        return token

    def get_session(self, token: str | None) -> SessionInfo | None:
        if not token or len(token) > 200:
            return None
        th = _token_hash(token)
        now = time.time()
        with self.db.write() as con:
            row = con.execute("SELECT * FROM sessions WHERE token_hash=?", (th,)).fetchone()
            if row is None:
                return None
            if row["expires_at"] < now or now - row["last_seen"] > self.s.session_idle_minutes * 60:
                con.execute("DELETE FROM sessions WHERE token_hash=?", (th,))
                return None
            con.execute("UPDATE sessions SET last_seen=? WHERE token_hash=?", (now, th))
            return SessionInfo(row["user_id"], th, row["created_at"], row["method"])

    def destroy_session(self, token: str | None) -> None:
        if token:
            with self.db.write() as con:
                con.execute("DELETE FROM sessions WHERE token_hash=?", (_token_hash(token),))

    def destroy_all_sessions(self, user_id: int, except_hash: str | None = None) -> None:
        with self.db.write() as con:
            con.execute("DELETE FROM sessions WHERE user_id=? AND token_hash IS NOT ?", (user_id, except_hash))

    # ------------------------------------------------------------------ bloqueo
    def lock_remaining(self, keys: list[str]) -> int:
        now = time.time()
        with self.db.connect() as con:
            q = "SELECT MAX(locked_until) AS lu FROM auth_failures WHERE key IN (%s)" % ",".join("?" * len(keys))
            row = con.execute(q, keys).fetchone()
        lu = row["lu"] or 0
        return max(0, int(lu - now + 0.999))

    def register_failure(self, keys: list[str]) -> int:
        """Registra un fallo; devuelve los segundos de bloqueo resultantes (0 si no se bloquea)."""
        now = time.time()
        locked = 0
        with self.db.write() as con:
            for key in keys:
                row = con.execute("SELECT * FROM auth_failures WHERE key=?", (key,)).fetchone()
                failures = 0
                if row and now - row["last_failure"] < self.s.failure_window_seconds:
                    failures = row["failures"]
                failures += 1
                locked_until = 0.0
                if failures >= self.s.max_failures:
                    extra = failures - self.s.max_failures
                    duration = min(self.s.lock_max_seconds, self.s.lock_base_seconds * (2 ** min(extra, 10)))
                    locked_until = now + duration
                    locked = max(locked, int(duration))
                con.execute(
                    "INSERT INTO auth_failures(key,failures,locked_until,last_failure) VALUES(?,?,?,?) "
                    "ON CONFLICT(key) DO UPDATE SET failures=excluded.failures, "
                    "locked_until=excluded.locked_until, last_failure=excluded.last_failure",
                    (key, failures, locked_until, now),
                )
        return locked

    def reset_failures(self, keys: list[str]) -> None:
        with self.db.write() as con:
            con.executemany("DELETE FROM auth_failures WHERE key=?", [(k,) for k in keys])

    # ------------------------------------------------------------------ auditoría
    def log_event(self, event: str, user_id: int | None, ip: str = "", user_agent: str = "", detail: str = "") -> None:
        with self.db.write() as con:
            con.execute(
                "INSERT INTO access_events(ts,user_id,event,ip,user_agent,detail) VALUES (?,?,?,?,?,?)",
                (time.time(), user_id, event, ip, user_agent[:300], detail[:300]),
            )
            con.execute("DELETE FROM access_events WHERE id NOT IN "
                        "(SELECT id FROM access_events ORDER BY id DESC LIMIT 5000)")
