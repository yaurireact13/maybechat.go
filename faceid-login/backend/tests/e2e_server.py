"""Servidor SOLO para pruebas end-to-end del navegador (no se usa en producción).

El navegador recibe una cámara virtual que reproduce una foto con ruido de sensor.
La detección y el reconocimiento son reales; como una foto no puede girar la
cabeza, este servidor simula la orientación siguiendo el paso que pide el reto
(oráculo de prueba). Con FACEID_E2E_REAL_POSE=1 se usa la orientación real.
"""
from __future__ import annotations

import os
import sys
from pathlib import Path

import uvicorn

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from app.certs import ensure_certificate  # noqa: E402
from app.config import Settings  # noqa: E402
from app.main import create_app  # noqa: E402
from app.vision.engine import FaceEngine  # noqa: E402
from app.vision.models import ensure_models  # noqa: E402

POSES = {"center": (0.02, 0.56), "left": (0.38, 0.56), "right": (-0.38, 0.56), "up": (0.02, 0.44),
         "center_end": (0.02, 0.56)}


def main():
    settings = Settings()
    settings.data_dir = Path(os.environ["FACEID_DATA_DIR"])
    paths = ensure_models(settings.models_dir)
    real = FaceEngine(paths["detector"], paths["recognizer"])
    holder = {}

    class OracleEngine:
        def analyze(self, image, with_embedding=True):
            a = real.analyze(image, with_embedding)
            if os.environ.get("FACEID_E2E_REAL_POSE") == "1":
                return a
            active = [c for c in holder["ctx"].challenges._items.values() if c.status == "active"]
            if active:
                step = max(active, key=lambda c: c.last_frame_at or c.created_at).current_step or "center"
                for f in a.faces:
                    f.yaw, f.pitch = POSES[step]
            return a

    app = create_app(settings, engine_factory=OracleEngine)
    holder["ctx"] = app.state.ctx
    cert, key = ensure_certificate(settings.data_dir / "certs")
    uvicorn.run(app, host="127.0.0.1", port=int(os.environ.get("PORT", "8443")), log_level="warning",
                ssl_certfile=str(cert), ssl_keyfile=str(key))


if __name__ == "__main__":
    main()
