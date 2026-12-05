"""Retos de verificación facial con detección de vida (liveness) activa.

Cada reto es una máquina de estados que recibe fotogramas en tiempo real:

* login / remote: posición frontal -> 2 movimientos aleatorios (izquierda, derecha,
  arriba, en orden aleatorio) -> regreso al frente. Se exige coincidencia
  biométrica en todo el recorrido.
* enroll: frente -> izquierda -> derecha -> arriba -> frente, con controles de
  calidad estrictos. Las plantillas se toman de los fotogramas válidos.

Defensas contra suplantación (todas en el servidor):
1. Reto aleatorio con tiempo límite: un vídeo pregrabado no conoce el orden.
2. Paralaje 3D de la nariz (ver pose.py): inclinar o rotar una foto no genera giro.
3. Consistencia de identidad en cada fotograma: impide alternar fotos/personas.
4. Continuidad espacial: saltos bruscos del rostro entre fotogramas se penalizan.
5. Detección de fotogramas idénticos (imagen estática o inyectada).
6. Un único rostro en escena.
"""
from __future__ import annotations

import random
import secrets
import statistics
import threading
import time
from dataclasses import dataclass, field

import numpy as np

from .config import Settings
from .vision.engine import FaceObservation, FrameAnalysis, best_match, cosine

LABELS = {
    "center": "Mira directamente a la cámara",
    "left": "Gira lentamente hacia la izquierda",
    "right": "Gira lentamente hacia la derecha",
    "up": "Mira ligeramente hacia arriba",
    "center_end": "Regresa a la posición frontal",
}

ISSUES = {
    "no_face": "No se detecta ningún rostro. Colócate frente a la cámara.",
    "multiple_faces": "Hay más de un rostro. Asegúrate de estar solo frente a la cámara.",
    "off_frame": "Centra tu rostro dentro del círculo.",
    "too_far": "Acércate un poco más a la cámara.",
    "too_close": "Aléjate un poco de la cámara.",
    "too_dark": "Iluminación insuficiente. Busca una luz frontal.",
    "too_bright": "Hay demasiada luz o contraluz. Evita luces fuertes detrás de ti.",
    "blurry": "La imagen está borrosa. Mantente quieto y limpia la lente.",
    "tilted": "Mantén la cabeza recta, sin inclinarla hacia los lados.",
    "static": "La imagen no cambia. Usa tu rostro real frente a la cámara.",
}

RESULTS = {
    "not_recognized": "No se pudo reconocer tu rostro. Inténtalo nuevamente o utiliza tu contraseña.",
    "liveness_failed": "No se pudo verificar que seas una persona real frente a la cámara. "
                       "Sigue las indicaciones de movimiento e inténtalo de nuevo.",
    "timeout": "Se agotó el tiempo de verificación. Inténtalo nuevamente.",
    "cancelled": "Verificación cancelada.",
}

STATIC_DIFF = 0.15          # diferencia media (niveles de gris) por debajo de la cual dos fotogramas son idénticos
STATIC_MAX_CONSECUTIVE = 12
MAX_JUMPS = 3
MAX_FRAMES = 900
IDENTITY_MAX_CONSECUTIVE = 3


@dataclass
class Challenge:
    kind: str                       # "login" | "enroll" | "remote"
    steps: list[str]
    settings: Settings
    ip: str
    user_id: int
    templates: np.ndarray | None = None
    pairing_id: str | None = None
    id: str = field(default_factory=lambda: secrets.token_urlsafe(24))
    created_at: float = field(default_factory=time.time)

    status: str = "active"
    reason: str | None = None
    finalized: bool = False
    step_index: int = 0
    hold: int = 0
    frames: int = 0
    last_frame_at: float = 0.0
    base_yaw: float | None = None
    base_pitch: float | None = None
    _center_yaws: list[float] = field(default_factory=list)
    _center_pitches: list[float] = field(default_factory=list)
    _center_embs: list[np.ndarray] = field(default_factory=list)
    anchor: np.ndarray | None = None
    scores: list[float] = field(default_factory=list)
    center_scores: list[float] = field(default_factory=list)
    collected: dict[str, list[tuple[float, np.ndarray]]] = field(default_factory=dict)
    _prev_sig: np.ndarray | None = None
    _prev_center: tuple[float, float, float] | None = None
    _static_run: int = 0
    _identity_run: int = 0
    jumps: int = 0
    lock: threading.Lock = field(default_factory=threading.Lock)
    last_state: dict = field(default_factory=dict)

    # ------------------------------------------------------------------ helpers
    @property
    def strict(self) -> bool:
        return self.kind == "enroll"

    @property
    def timeout(self) -> float:
        return self.settings.enroll_timeout_seconds if self.strict else self.settings.challenge_timeout_seconds

    @property
    def current_step(self) -> str | None:
        return self.steps[self.step_index] if self.step_index < len(self.steps) else None

    def hold_required(self, step: str | None) -> int:
        if step in ("center", "center_end"):
            return 4 if self.strict else 3
        return 3 if self.strict else 2

    def _quality_issue(self, f: FaceObservation) -> str | None:
        if not f.inside:
            return "off_frame"
        if f.size_ratio < (0.20 if self.strict else 0.14):
            return "too_far"
        if f.size_ratio > 0.90:
            return "too_close"
        if f.brightness < (55 if self.strict else 40):
            return "too_dark"
        if f.brightness > (215 if self.strict else 230):
            return "too_bright"
        if f.sharpness < (35 if self.strict else 20):
            return "blurry"
        if abs(f.roll) > 25:
            return "tilted"
        return None

    def _pose_progress(self, step: str, f: FaceObservation) -> tuple[bool, float]:
        s = self.settings
        if step == "center":
            ok = abs(f.yaw) < 0.20
            return ok, 1.0 if ok else max(0.0, 1 - (abs(f.yaw) - 0.20) / 0.3)
        by = self.base_yaw if self.base_yaw is not None else 0.0
        bp = self.base_pitch if self.base_pitch is not None else f.pitch
        dyaw, dpitch = f.yaw - by, bp - f.pitch
        if step == "left":
            return dyaw >= s.yaw_turn_threshold, max(0.0, min(1.0, dyaw / s.yaw_turn_threshold))
        if step == "right":
            return -dyaw >= s.yaw_turn_threshold, max(0.0, min(1.0, -dyaw / s.yaw_turn_threshold))
        if step == "up":
            return dpitch >= s.pitch_up_threshold, max(0.0, min(1.0, dpitch / s.pitch_up_threshold))
        if step == "center_end":
            ok = abs(dyaw) < 0.10 and abs(dpitch) < 0.06
            return ok, 1.0 if ok else max(0.0, 1 - max(abs(dyaw) / 0.3, abs(dpitch) / 0.15))
        return False, 0.0

    def _fail(self, reason: str) -> None:
        self.status = "failed"
        self.reason = reason

    # ------------------------------------------------------------------ API
    def cancel(self) -> None:
        with self.lock:
            if self.status == "active":
                self._fail("cancelled")

    def process(self, analysis: FrameAnalysis, now: float | None = None) -> dict:
        now = now or time.time()
        with self.lock:
            issue = None
            progress = 0.0
            face_box = None
            if self.status == "active":
                if now - self.created_at > self.timeout:
                    self._fail("timeout")
                elif self.frames >= MAX_FRAMES:
                    self._fail("timeout")
            if self.status == "active":
                self.frames += 1
                issue, progress, face_box = self._step(analysis, now)
            self.last_frame_at = now
            self.last_state = self._state(issue, progress, face_box, analysis, now)
            return self.last_state

    def _step(self, a: FrameAnalysis, now: float):
        face_box = None
        if not a.faces:
            self.hold = 0
            return "no_face", 0.0, None
        f = a.primary
        x, y, w, h = f.box
        face_box = {"x": x / a.width, "y": y / a.height, "w": w / a.width, "h": h / a.height}
        if len(a.faces) > 1:
            self.hold = 0
            return "multiple_faces", 0.0, face_box

        # --- 5. fotogramas idénticos
        identical = False
        if f.signature is not None and self._prev_sig is not None and f.signature.shape == self._prev_sig.shape:
            identical = float(np.abs(f.signature - self._prev_sig).mean()) < STATIC_DIFF
        self._prev_sig = f.signature
        self._static_run = self._static_run + 1 if identical else 0
        if self._static_run >= STATIC_MAX_CONSECUTIVE:
            self._fail("liveness_failed")
            return "static", 0.0, face_box

        # --- 4. continuidad espacial
        cx, cy = x + w / 2, y + h / 2
        if self._prev_center is not None:
            px, py, pw = self._prev_center
            dt = now - self.last_frame_at
            if dt < 0.5 and np.hypot(cx - px, cy - py) > 0.6 * max(pw, w):
                self.jumps += 1
                self.hold = 0
                if self.jumps > MAX_JUMPS:
                    self._fail("liveness_failed")
                    return None, 0.0, face_box
        self._prev_center = (cx, cy, w)

        quality = self._quality_issue(f)
        if quality:
            self.hold = 0
            return quality, 0.0, face_box
        if f.embedding is None:
            self.hold = 0
            return "no_face", 0.0, face_box

        # --- 3. consistencia de identidad
        if self.anchor is None:
            self.anchor = f.embedding
        if cosine(f.embedding, self.anchor) < self.settings.identity_consistency_threshold:
            self._identity_run += 1
            self.hold = 0
            if self._identity_run >= IDENTITY_MAX_CONSECUTIVE:
                self._fail("liveness_failed")
            return None, 0.0, face_box
        self._identity_run = 0

        score = None
        if self.templates is not None:
            score = best_match(f.embedding, self.templates)

        step = self.current_step
        ok, progress = self._pose_progress(step, f)
        if identical:
            ok = False  # un fotograma repetido nunca suma progreso
        if ok:
            self.hold += 1
            if score is not None:
                self.scores.append(score)
            if step == "center":
                self._center_yaws.append(f.yaw)
                self._center_pitches.append(f.pitch)
                self._center_embs.append(f.embedding)
                if score is not None:
                    self.center_scores.append(score)
            if self.strict:
                self.collected.setdefault(f"{self.step_index}:{step}", []).append((f.sharpness, f.embedding))
        else:
            self.hold = 0

        if self.hold >= self.hold_required(step):
            self.hold = 0
            if step == "center":
                self.base_yaw = statistics.median(self._center_yaws)
                self.base_pitch = statistics.median(self._center_pitches)
                mean = np.mean(np.stack(self._center_embs), axis=0)
                self.anchor = mean
                if self.templates is not None and statistics.median(self.center_scores) < self.settings.match_threshold:
                    self._fail("not_recognized")
                    return None, progress, face_box
            self.step_index += 1
            if self.step_index >= len(self.steps):
                self._complete()
        return None, progress, face_box

    def _complete(self) -> None:
        if self.templates is not None:
            t = self.settings.match_threshold
            if not self.scores or statistics.median(self.scores) < t:
                self._fail("not_recognized")
                return
            share = sum(1 for s in self.scores if s >= t - 0.05) / len(self.scores)
            if share < 0.75:
                self._fail("not_recognized")
                return
        self.status = "success"

    def enrollment_embeddings(self) -> np.ndarray:
        """Hasta 3 embeddings por paso, priorizando los fotogramas más nítidos."""
        out = []
        for _, items in sorted(self.collected.items()):
            items = sorted(items, key=lambda it: it[0], reverse=True)[:3]
            out.extend(e for _, e in items)
        return np.stack(out).astype(np.float32)

    def _state(self, issue, progress, face_box, a: FrameAnalysis | None, now: float) -> dict:
        step = self.current_step
        message = ISSUES.get(issue) if issue else (LABELS.get(step) if step else "")
        if self.status != "active":
            message = RESULTS.get(self.reason, "") if self.status == "failed" else "Verificación completada."
        return {
            "status": self.status,
            "reason": self.reason,
            "kind": self.kind,
            "steps": [{"key": k, "label": LABELS[k], "done": i < self.step_index} for i, k in enumerate(self.steps)],
            "step": self.step_index,
            "current": step,
            "instruction": LABELS.get(step, "") if step else "",
            "issue": issue,
            "message": message,
            "progress": round(float(progress), 3),
            "hold": self.hold,
            "hold_required": self.hold_required(step),
            "face": face_box,
            "faces": len(a.faces) if a else 0,
            "remaining": max(0, int(self.timeout - (now - self.created_at))),
        }


def login_steps(n_moves: int) -> list[str]:
    moves = ["left", "right", "up"]
    random.SystemRandom().shuffle(moves)
    return ["center", *moves[: max(1, min(3, n_moves))], "center_end"]


ENROLL_STEPS = ["center", "left", "right", "up", "center_end"]


class ChallengeStore:
    MAX_PER_IP = 3

    def __init__(self):
        self._items: dict[str, Challenge] = {}
        self._lock = threading.Lock()

    def _cleanup(self, now: float) -> None:
        for cid in [k for k, c in self._items.items() if now - c.created_at > c.timeout + 60]:
            del self._items[cid]

    def add(self, ch: Challenge) -> Challenge:
        with self._lock:
            now = time.time()
            self._cleanup(now)
            mine = sorted((c for c in self._items.values() if c.ip == ch.ip), key=lambda c: c.created_at)
            while len(mine) >= self.MAX_PER_IP:
                old = mine.pop(0)
                old.cancel()
                self._items.pop(old.id, None)
            self._items[ch.id] = ch
            return ch

    def get(self, cid: str, ip: str) -> Challenge | None:
        with self._lock:
            ch = self._items.get(cid)
            if ch is None or not secrets.compare_digest(ch.ip, ip):
                return None
            return ch

    def remove(self, cid: str) -> None:
        with self._lock:
            self._items.pop(cid, None)
