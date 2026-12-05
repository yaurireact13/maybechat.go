from __future__ import annotations

import sys
from pathlib import Path

import cv2
import numpy as np
import pytest
from fastapi.testclient import TestClient

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from app.config import Settings  # noqa: E402
from app.main import create_app  # noqa: E402
from app.vision.engine import FaceEngine  # noqa: E402
from app.vision.models import ensure_models  # noqa: E402

FIX = Path(__file__).parent / "fixtures"
PASSWORD = "Contraseña-Segura-2026"

POSES = {  # (yaw, pitch) simulados para cada paso del reto
    "center": (0.02, 0.56),
    "left": (0.38, 0.56),
    "right": (-0.38, 0.56),
    "up": (0.02, 0.44),
    "center_end": (0.02, 0.56),
}


@pytest.fixture(scope="session")
def real_engine() -> FaceEngine:
    paths = ensure_models(Settings().models_dir)
    return FaceEngine(paths["detector"], paths["recognizer"])


class ScriptedPoseEngine:
    """Detección y embeddings REALES (YuNet + SFace); solo la orientación se simula,
    porque con fotos fijas no se puede girar la cabeza. Sirve para probar el flujo
    completo de registro/acceso con biometría real."""

    def __init__(self, real: FaceEngine):
        self.real = real
        self.pose: tuple[float, float] | None = None

    def analyze(self, image, with_embedding=True):
        a = self.real.analyze(image, with_embedding)
        if self.pose is not None:
            for f in a.faces:
                f.yaw, f.pitch = self.pose
        return a


def load(name: str) -> np.ndarray:
    img = cv2.imread(str(FIX / name))
    assert img is not None, name
    return img


_rng = np.random.default_rng(1234)


def jpeg(img: np.ndarray, noise: bool = True) -> bytes:
    """Codifica un fotograma; añade ruido leve como el de un sensor real."""
    if noise:
        n = _rng.normal(0, 2.0, img.shape)
        shift = _rng.integers(-2, 3, size=2)
        img = np.roll(np.clip(img.astype(np.float32) + n, 0, 255).astype(np.uint8), tuple(shift), axis=(0, 1))
    ok, buf = cv2.imencode(".jpg", img, [cv2.IMWRITE_JPEG_QUALITY, 90])
    assert ok
    return buf.tobytes()


def make_settings(tmp_path: Path, **over) -> Settings:
    s = Settings()
    s.data_dir = tmp_path / "data"
    s.frontend_dist = tmp_path / "no-dist"
    s.allow_remote_setup = True
    s.min_frame_interval_ms = 0
    for k, v in over.items():
        setattr(s, k, v)
    return s


@pytest.fixture
def engine(real_engine) -> ScriptedPoseEngine:
    return ScriptedPoseEngine(real_engine)


@pytest.fixture
def app(tmp_path, engine):
    return create_app(make_settings(tmp_path), engine_factory=lambda: engine)


def new_client(app) -> TestClient:
    return TestClient(app, base_url="https://testserver", headers={"x-faceid-request": "1"})


@pytest.fixture
def client(app) -> TestClient:
    return new_client(app)


@pytest.fixture
def account(client):
    r = client.post("/api/setup", json={"name": "Ana Pérez", "password": PASSWORD})
    assert r.status_code == 200, r.text
    client.post("/api/auth/logout")
    client.cookies.clear()
    return client


def drive(client, url_frame: str, img: np.ndarray, engine: ScriptedPoseEngine | None,
          max_frames: int = 80, image_for_step=None, noise=True) -> dict:
    """Envía fotogramas siguiendo las instrucciones del servidor hasta terminar."""
    state = {"current": "center", "status": "active"}
    for _ in range(max_frames):
        step = state.get("current") or "center"
        if engine is not None:
            engine.pose = POSES[step]
        frame_img = image_for_step(step) if image_for_step else img
        r = client.post(url_frame, content=jpeg(frame_img, noise), headers={"content-type": "image/jpeg"})
        assert r.status_code == 200, r.text
        state = r.json()
        if state["status"] != "active":
            return state
    return state


def enroll(client, engine, img_name="person_a_1.jpg") -> dict:
    r = client.post("/api/face/enroll/start", json={"password": PASSWORD})
    assert r.status_code == 200, r.text
    cid = r.json()["challenge_id"]
    return drive(client, f"/api/face/challenge/{cid}/frame", load(img_name), engine)
