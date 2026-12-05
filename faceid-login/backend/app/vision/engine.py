"""Motor de visión: detección (YuNet), calidad de captura, orientación y embeddings (SFace).

No guarda imágenes: cada fotograma se analiza en memoria y se descarta.
"""
from __future__ import annotations

import threading
from dataclasses import dataclass, field
from pathlib import Path

import cv2
import numpy as np

from .pose import estimate_pose

MODEL_ID = "opencv-sface-2021dec"
EMBEDDING_DIM = 128


@dataclass
class FaceObservation:
    box: tuple[float, float, float, float]  # x, y, w, h en píxeles
    score: float
    landmarks: np.ndarray
    yaw: float
    pitch: float
    roll: float
    brightness: float = 0.0
    sharpness: float = 0.0
    size_ratio: float = 0.0
    inside: bool = True
    embedding: np.ndarray | None = None
    signature: np.ndarray | None = None  # miniatura 24x24 para detectar imágenes estáticas


@dataclass
class FrameAnalysis:
    width: int
    height: int
    faces: list[FaceObservation] = field(default_factory=list)

    @property
    def primary(self) -> FaceObservation | None:
        if not self.faces:
            return None
        return max(self.faces, key=lambda f: f.box[2] * f.box[3])


def cosine(a: np.ndarray, b: np.ndarray) -> float:
    a = np.asarray(a, dtype=np.float32).ravel()
    b = np.asarray(b, dtype=np.float32).ravel()
    return float(np.dot(a, b) / (np.linalg.norm(a) * np.linalg.norm(b) + 1e-9))


def best_match(embedding: np.ndarray, templates: np.ndarray, top_k: int = 3) -> float:
    """Media de las k mejores similitudes contra las plantillas registradas."""
    t = templates / (np.linalg.norm(templates, axis=1, keepdims=True) + 1e-9)
    e = embedding.ravel() / (np.linalg.norm(embedding) + 1e-9)
    sims = np.sort(t @ e)[::-1]
    return float(sims[: min(top_k, len(sims))].mean())


class FaceEngine:
    def __init__(self, detector_path: Path, recognizer_path: Path, score_threshold: float = 0.85):
        self._lock = threading.Lock()
        self._detector = cv2.FaceDetectorYN.create(str(detector_path), "", (320, 320), score_threshold, 0.3, 50)
        self._recognizer = cv2.FaceRecognizerSF.create(str(recognizer_path), "")

    # cv2.dnn no es thread-safe: todas las llamadas se serializan.
    def analyze(self, image: np.ndarray, with_embedding: bool = True) -> FrameAnalysis:
        h, w = image.shape[:2]
        with self._lock:
            self._detector.setInputSize((w, h))
            _, raw = self._detector.detect(image)
            result = FrameAnalysis(width=w, height=h)
            if raw is None:
                return result
            gray = cv2.cvtColor(image, cv2.COLOR_BGR2GRAY)
            for row in raw:
                x, y, bw, bh = (float(v) for v in row[:4])
                lms = row[4:14].reshape(5, 2).astype(np.float32)
                yaw, pitch, roll = estimate_pose(lms)
                obs = FaceObservation(box=(x, y, bw, bh), score=float(row[14]), landmarks=lms,
                                      yaw=yaw, pitch=pitch, roll=roll)
                self._quality(gray, obs, w, h)
                result.faces.append(obs)
            primary = result.primary
            if with_embedding and primary is not None and len(result.faces) == 1:
                idx = result.faces.index(primary)
                aligned = self._recognizer.alignCrop(image, raw[idx])
                primary.embedding = self._recognizer.feature(aligned).astype(np.float32).ravel().copy()
            return result

    @staticmethod
    def _quality(gray: np.ndarray, obs: FaceObservation, w: int, h: int) -> None:
        x, y, bw, bh = obs.box
        margin = 0.02
        obs.inside = x >= -bw * margin and y >= -bh * margin and x + bw <= w * (1 + margin) and y + bh <= h * (1 + margin)
        x0, y0 = max(int(x), 0), max(int(y), 0)
        x1, y1 = min(int(x + bw), w), min(int(y + bh), h)
        obs.size_ratio = bw / float(min(w, h))
        if x1 - x0 < 8 or y1 - y0 < 8:
            return
        roi = gray[y0:y1, x0:x1]
        obs.brightness = float(roi.mean())
        norm = cv2.resize(roi, (128, int(128 * roi.shape[0] / roi.shape[1]) or 1), interpolation=cv2.INTER_AREA)
        obs.sharpness = float(cv2.Laplacian(norm, cv2.CV_64F).var())
        obs.signature = cv2.resize(roi, (24, 24), interpolation=cv2.INTER_AREA).astype(np.float32)


def decode_jpeg(data: bytes, max_side: int = 1920) -> np.ndarray | None:
    arr = np.frombuffer(data, dtype=np.uint8)
    img = cv2.imdecode(arr, cv2.IMREAD_COLOR)
    if img is None:
        return None
    h, w = img.shape[:2]
    if max(h, w) > max_side:
        scale = max_side / float(max(h, w))
        img = cv2.resize(img, (int(w * scale), int(h * scale)), interpolation=cv2.INTER_AREA)
    return img
