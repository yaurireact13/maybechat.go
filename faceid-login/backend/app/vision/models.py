"""Descarga y verificación (SHA-256) de los modelos ONNX de OpenCV Zoo (licencia Apache-2.0)."""
from __future__ import annotations

import hashlib
import logging
import urllib.request
from pathlib import Path

log = logging.getLogger("faceid.models")

MODELS = {
    "detector": {
        "file": "face_detection_yunet_2023mar.onnx",
        "sha256": "8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4",
        "urls": [
            "https://media.githubusercontent.com/media/opencv/opencv_zoo/main/models/face_detection_yunet/face_detection_yunet_2023mar.onnx",
            "https://huggingface.co/opencv/face_detection_yunet/resolve/main/face_detection_yunet_2023mar.onnx",
        ],
    },
    "recognizer": {
        "file": "face_recognition_sface_2021dec.onnx",
        "sha256": "0ba9fbfa01b5270c96627c4ef784da859931e02f04419c829e83484087c34e79",
        "urls": [
            "https://media.githubusercontent.com/media/opencv/opencv_zoo/main/models/face_recognition_sface/face_recognition_sface_2021dec.onnx",
            "https://huggingface.co/opencv/face_recognition_sface/resolve/main/face_recognition_sface_2021dec.onnx",
        ],
    },
}


def _sha256(path: Path) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def model_path(models_dir: Path, name: str) -> Path:
    return Path(models_dir) / MODELS[name]["file"]


def ensure_models(models_dir: Path) -> dict[str, Path]:
    models_dir = Path(models_dir)
    models_dir.mkdir(parents=True, exist_ok=True)
    out: dict[str, Path] = {}
    for name, spec in MODELS.items():
        dest = models_dir / spec["file"]
        if dest.exists() and _sha256(dest) == spec["sha256"]:
            out[name] = dest
            continue
        last_err: Exception | None = None
        for url in spec["urls"]:
            tmp = dest.with_suffix(".part")
            try:
                log.info("Descargando %s desde %s", spec["file"], url)
                print(f"  Descargando modelo {spec['file']} ...", flush=True)
                urllib.request.urlretrieve(url, tmp)
                digest = _sha256(tmp)
                if digest != spec["sha256"]:
                    raise ValueError(f"SHA-256 no coincide ({digest})")
                tmp.replace(dest)
                out[name] = dest
                break
            except Exception as exc:  # noqa: BLE001
                last_err = exc
                tmp.unlink(missing_ok=True)
        else:
            raise RuntimeError(
                f"No se pudo descargar {spec['file']}: {last_err}. "
                f"Descárgalo manualmente y colócalo en {models_dir}"
            )
    return out
