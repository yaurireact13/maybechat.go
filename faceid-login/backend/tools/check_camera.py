"""Diagnóstico de cámaras USB desde Python (útil para la Micronics Magnus MIC W701).

    python tools/check_camera.py            # lista cámaras y resoluciones
    python tools/check_camera.py --preview 0  # vista previa con detección facial (q para salir)

En Windows usa DirectShow (CAP_DSHOW), que es el backend más compatible con
cámaras UVC como la MIC W701. La app web NO depende de este script: el navegador
accede a la cámara directamente; esto solo sirve para descartar problemas de
driver, cable o permisos.
"""
from __future__ import annotations

import argparse
import os
import sys
import time

import cv2

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

BACKEND = cv2.CAP_DSHOW if os.name == "nt" else cv2.CAP_ANY
RESOLUTIONS = [(2560, 1440), (1920, 1080), (1280, 720), (640, 480)]


def probe(index: int) -> None:
    cap = cv2.VideoCapture(index, BACKEND)
    if not cap.isOpened():
        return
    print(f"\nCámara índice {index}: abierta")
    for w, h in RESOLUTIONS:
        cap.set(cv2.CAP_PROP_FOURCC, cv2.VideoWriter_fourcc(*"MJPG"))
        cap.set(cv2.CAP_PROP_FRAME_WIDTH, w)
        cap.set(cv2.CAP_PROP_FRAME_HEIGHT, h)
        ok, frame = cap.read()
        got = f"{frame.shape[1]}x{frame.shape[0]}" if ok else "sin imagen"
        print(f"  pedida {w}x{h:<5} -> obtenida {got}")
    cap.release()


def preview(index: int) -> None:
    from app.config import Settings
    from app.vision.engine import FaceEngine
    from app.vision.models import ensure_models
    paths = ensure_models(Settings().models_dir)
    engine = FaceEngine(paths["detector"], paths["recognizer"])
    cap = cv2.VideoCapture(index, BACKEND)
    cap.set(cv2.CAP_PROP_FRAME_WIDTH, 1280)
    cap.set(cv2.CAP_PROP_FRAME_HEIGHT, 720)
    t0, n = time.time(), 0
    while True:
        ok, frame = cap.read()
        if not ok:
            print("No se recibe imagen de la cámara.")
            break
        a = engine.analyze(frame, with_embedding=False)
        for f in a.faces:
            x, y, w, h = map(int, f.box)
            cv2.rectangle(frame, (x, y), (x + w, y + h), (0, 200, 120), 2)
            cv2.putText(frame, f"yaw {f.yaw:+.2f} pitch {f.pitch:.2f} luz {f.brightness:.0f} nitidez {f.sharpness:.0f}",
                        (x, max(20, y - 8)), cv2.FONT_HERSHEY_SIMPLEX, 0.5, (0, 200, 120), 1)
        n += 1
        cv2.putText(frame, f"{n / (time.time() - t0):.1f} fps", (10, 24), cv2.FONT_HERSHEY_SIMPLEX, 0.6, (255, 255, 255), 2)
        cv2.imshow("FACE ID - diagnostico (q para salir)", frame)
        if cv2.waitKey(1) & 0xFF == ord("q"):
            break
    cap.release()
    cv2.destroyAllWindows()


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--preview", type=int, metavar="INDICE")
    args = ap.parse_args()
    if args.preview is not None:
        preview(args.preview)
    else:
        print("Buscando cámaras (índices 0-5)...")
        for i in range(6):
            probe(i)
