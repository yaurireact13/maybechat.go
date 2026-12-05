"""Configuración centralizada. Todo se puede ajustar con variables de entorno FACEID_*."""
from __future__ import annotations

import os
from dataclasses import dataclass, field
from pathlib import Path

BACKEND_DIR = Path(__file__).resolve().parent.parent
PROJECT_DIR = BACKEND_DIR.parent


def _env(name: str, default):
    raw = os.environ.get(f"FACEID_{name}")
    if raw is None:
        return default
    if isinstance(default, bool):
        return raw.strip().lower() in ("1", "true", "yes", "si", "on")
    if isinstance(default, int):
        return int(raw)
    if isinstance(default, float):
        return float(raw)
    return raw


@dataclass
class Settings:
    data_dir: Path = field(default_factory=lambda: Path(_env("DATA_DIR", str(BACKEND_DIR / "data"))))
    models_dir: Path = field(default_factory=lambda: Path(_env("MODELS_DIR", str(BACKEND_DIR / "models"))))
    frontend_dist: Path = field(default_factory=lambda: Path(_env("FRONTEND_DIST", str(PROJECT_DIR / "frontend" / "dist"))))

    # Sesiones
    session_idle_minutes: int = field(default_factory=lambda: _env("SESSION_IDLE_MINUTES", 30))
    session_max_hours: int = field(default_factory=lambda: _env("SESSION_MAX_HOURS", 12))
    cookie_secure: bool = field(default_factory=lambda: _env("COOKIE_SECURE", True))

    # Protección contra fuerza bruta
    max_failures: int = field(default_factory=lambda: _env("MAX_FAILURES", 5))
    lock_base_seconds: int = field(default_factory=lambda: _env("LOCK_BASE_SECONDS", 30))
    lock_max_seconds: int = field(default_factory=lambda: _env("LOCK_MAX_SECONDS", 900))
    failure_window_seconds: int = field(default_factory=lambda: _env("FAILURE_WINDOW_SECONDS", 900))

    # Biometría (SFace, similitud coseno). OpenCV recomienda 0.363; usamos un umbral más estricto.
    match_threshold: float = field(default_factory=lambda: _env("MATCH_THRESHOLD", 0.42))
    identity_consistency_threshold: float = field(default_factory=lambda: _env("IDENTITY_THRESHOLD", 0.30))
    detector_score: float = field(default_factory=lambda: _env("DETECTOR_SCORE", 0.85))

    # Liveness (prueba de movimiento con reto aleatorio)
    yaw_turn_threshold: float = field(default_factory=lambda: _env("YAW_TURN", 0.22))
    pitch_up_threshold: float = field(default_factory=lambda: _env("PITCH_UP", 0.07))
    challenge_timeout_seconds: int = field(default_factory=lambda: _env("CHALLENGE_TIMEOUT", 30))
    enroll_timeout_seconds: int = field(default_factory=lambda: _env("ENROLL_TIMEOUT", 90))
    login_challenge_steps: int = field(default_factory=lambda: _env("LOGIN_CHALLENGE_STEPS", 2))
    min_frame_interval_ms: int = field(default_factory=lambda: _env("MIN_FRAME_INTERVAL_MS", 60))
    max_frame_bytes: int = field(default_factory=lambda: _env("MAX_FRAME_BYTES", 1_500_000))

    # Emparejamiento celular <-> cámara USB de la PC
    pairing_ttl_seconds: int = field(default_factory=lambda: _env("PAIRING_TTL", 120))

    # El alta inicial solo se permite desde la propia PC (127.0.0.1) salvo que se habilite.
    allow_remote_setup: bool = field(default_factory=lambda: _env("ALLOW_REMOTE_SETUP", False))

    @property
    def db_path(self) -> Path:
        return self.data_dir / "faceid.db"

    def ensure_dirs(self) -> None:
        self.data_dir.mkdir(parents=True, exist_ok=True)
        self.models_dir.mkdir(parents=True, exist_ok=True)
