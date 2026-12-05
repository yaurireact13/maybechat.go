"""Estado compartido de la aplicación y dependencias de FastAPI."""
from __future__ import annotations

import ipaddress
import secrets
import threading
import time
from dataclasses import dataclass, field

import numpy as np
from fastapi import HTTPException, Request

from .config import Settings
from .crypto import TemplateCipher
from .db import Database
from .liveness import ChallengeStore
from .security import SESSION_COOKIE, Security, SessionInfo
from .vision.engine import EMBEDDING_DIM, MODEL_ID


# --------------------------------------------------------------------------- emparejamiento remoto
@dataclass
class Pairing:
    id: str
    code: str
    requester_ip: str
    requester_ua: str
    created_at: float
    expires_at: float
    status: str = "pending"  # pending | claimed | approved | consumed | failed | rejected | expired
    user_id: int | None = None
    message: str = ""


class PairingStore:
    def __init__(self, ttl: int):
        self.ttl = ttl
        self._items: dict[str, Pairing] = {}
        self._lock = threading.Lock()

    def _expire(self, now: float) -> None:
        for p in list(self._items.values()):
            if now > p.expires_at and p.status in ("pending", "claimed"):
                p.status = "expired"
            if now > p.expires_at + 300:
                del self._items[p.id]

    def create(self, ip: str, ua: str) -> Pairing:
        with self._lock:
            now = time.time()
            self._expire(now)
            for p in self._items.values():  # una solicitud activa por dispositivo
                if p.requester_ip == ip and p.status in ("pending", "claimed"):
                    p.status = "expired"
            active = {p.code for p in self._items.values() if p.status in ("pending", "claimed")}
            code = f"{secrets.randbelow(10**6):06d}"
            while code in active:
                code = f"{secrets.randbelow(10**6):06d}"
            p = Pairing(secrets.token_urlsafe(32), code, ip, ua[:200], now, now + self.ttl)
            self._items[p.id] = p
            return p

    def get(self, pid: str) -> Pairing | None:
        with self._lock:
            self._expire(time.time())
            return self._items.get(pid)

    def claim(self, code: str) -> Pairing | None:
        with self._lock:
            self._expire(time.time())
            for p in self._items.values():
                if p.status == "pending" and secrets.compare_digest(p.code, code):
                    p.status = "claimed"
                    return p
            return None


# --------------------------------------------------------------------------- contexto
@dataclass
class AppContext:
    settings: Settings
    db: Database
    security: Security
    cipher: TemplateCipher
    engine_factory: object
    challenges: ChallengeStore = field(default_factory=ChallengeStore)
    pairings: PairingStore | None = None
    _engine: object = None
    _engine_lock: threading.Lock = field(default_factory=threading.Lock)

    @property
    def engine(self):
        if self._engine is None:
            with self._engine_lock:
                if self._engine is None:
                    self._engine = self.engine_factory()
        return self._engine

    # ---------------------------------------------------------------- usuario
    def get_user(self):
        with self.db.connect() as con:
            return con.execute("SELECT * FROM users ORDER BY id LIMIT 1").fetchone()

    def get_user_by_id(self, uid: int):
        with self.db.connect() as con:
            return con.execute("SELECT * FROM users WHERE id=?", (uid,)).fetchone()

    def face_enrolled(self, uid: int) -> dict | None:
        with self.db.connect() as con:
            row = con.execute("SELECT count, created_at, model FROM face_templates WHERE user_id=?", (uid,)).fetchone()
        return dict(row) if row else None

    def load_templates(self, uid: int) -> np.ndarray | None:
        with self.db.connect() as con:
            row = con.execute("SELECT * FROM face_templates WHERE user_id=?", (uid,)).fetchone()
        if row is None or row["model"] != MODEL_ID:
            return None
        return self.cipher.decrypt(uid, row["blob"], row["dim"])

    def save_templates(self, uid: int, embeddings: np.ndarray) -> None:
        blob = self.cipher.encrypt(uid, embeddings)
        with self.db.write() as con:
            con.execute(
                "INSERT INTO face_templates(user_id,model,dim,count,blob,created_at) VALUES(?,?,?,?,?,?) "
                "ON CONFLICT(user_id) DO UPDATE SET model=excluded.model, dim=excluded.dim, "
                "count=excluded.count, blob=excluded.blob, created_at=excluded.created_at",
                (uid, MODEL_ID, EMBEDDING_DIM, len(embeddings), blob, time.time()),
            )

    def delete_templates(self, uid: int) -> None:
        with self.db.write() as con:
            con.execute("DELETE FROM face_templates WHERE user_id=?", (uid,))


def ctx_of(request: Request) -> AppContext:
    return request.app.state.ctx


def client_ip(request: Request) -> str:
    return request.client.host if request.client else "unknown"


def user_agent(request: Request) -> str:
    return request.headers.get("user-agent", "")[:300]


def is_loopback(ip: str) -> bool:
    try:
        return ipaddress.ip_address(ip).is_loopback
    except ValueError:
        return False


def lock_keys(ip: str) -> list[str]:
    return ["user", f"ip:{ip}"]


def require_session(request: Request) -> SessionInfo:
    ctx = ctx_of(request)
    sess = ctx.security.get_session(request.cookies.get(SESSION_COOKIE))
    if sess is None:
        raise HTTPException(status_code=401, detail={"error": "unauthorized", "message": "Inicia sesión para continuar."})
    return sess


def locked_error(seconds: int) -> HTTPException:
    return HTTPException(
        status_code=429,
        detail={"error": "locked", "retry_after": seconds,
                "message": f"Demasiados intentos fallidos. Espera {seconds} segundos e inténtalo de nuevo."},
        headers={"Retry-After": str(seconds)},
    )


def set_session_cookie(response, token: str, settings: Settings) -> None:
    response.set_cookie(
        SESSION_COOKIE, token, httponly=True, secure=settings.cookie_secure, samesite="strict",
        path="/", max_age=settings.session_max_hours * 3600,
    )
