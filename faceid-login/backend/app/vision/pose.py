"""Estimación de orientación de la cabeza a partir de los 5 puntos de YuNet.

Puntos (en la imagen SIN espejo que envía el navegador):
0 ojo derecho del sujeto (x menor), 1 ojo izquierdo, 2 punta de la nariz,
3 comisura derecha, 4 comisura izquierda.

La punta de la nariz sobresale del plano de la cara. Al girar la cabeza, se
desplaza respecto al punto medio de los ojos (paralaje 3D). Una foto plana que
se inclina o rota no produce ese desplazamiento, lo que ayuda contra suplantación.

yaw  > 0  -> el usuario gira hacia SU izquierda; yaw < 0 -> hacia su derecha.
pitch     -> posición vertical relativa de la nariz entre ojos (0) y boca (1);
             disminuye al mirar hacia arriba.
"""
from __future__ import annotations

import math

import numpy as np


def estimate_pose(landmarks: np.ndarray) -> tuple[float, float, float]:
    pts = np.asarray(landmarks, dtype=np.float64).reshape(5, 2)
    right_eye, left_eye = pts[0], pts[1]
    eye_mid = (right_eye + left_eye) / 2.0
    roll = math.atan2(left_eye[1] - right_eye[1], left_eye[0] - right_eye[0])

    # Compensar inclinación lateral (roll) para que no afecte a yaw/pitch.
    c, s = math.cos(-roll), math.sin(-roll)
    rot = np.array([[c, -s], [s, c]])
    p = (pts - eye_mid) @ rot.T

    eye_dist = max(np.linalg.norm(p[1] - p[0]), 1e-6)
    nose = p[2]
    mouth_mid = (p[3] + p[4]) / 2.0
    yaw = float(nose[0] / eye_dist)
    denom = mouth_mid[1] if abs(mouth_mid[1]) > 1e-6 else 1e-6
    pitch = float(nose[1] / denom)
    return yaw, pitch, math.degrees(roll)
