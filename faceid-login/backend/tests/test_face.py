"""Registro facial, reconocimiento, rechazo y pruebas básicas contra suplantación.

La detección y los embeddings son REALES (YuNet + SFace sobre fotografías).
"""
import numpy as np
import pytest
from cryptography.exceptions import InvalidTag

from app.liveness import ENROLL_STEPS
from app.vision.pose import estimate_pose

from .conftest import PASSWORD, drive, enroll, jpeg, load


def start_login(client):
    r = client.post("/api/face/login/start")
    assert r.status_code == 200, r.text
    return f"/api/face/challenge/{r.json()['challenge_id']}/frame", r.json()


# --------------------------------------------------------------------------- sin registro
def test_face_login_without_enrollment(account):
    r = account.post("/api/face/login/start")
    assert r.status_code == 409
    assert r.json()["detail"]["message"] == "No tienes Face ID configurado."
    assert account.get("/api/status").json()["face_enrolled"] is False


def test_enroll_requires_correct_password(account):
    r = account.post("/api/face/enroll/start", json={"password": "incorrecta"})
    assert r.status_code == 401


# --------------------------------------------------------------------------- registro + acceso
def test_enroll_follows_required_angles(account, engine):
    r = account.post("/api/face/enroll/start", json={"password": PASSWORD})
    assert [s["key"] for s in r.json()["steps"]] == ENROLL_STEPS
    state = enroll(account, engine)
    assert state["status"] == "success", state
    assert state["message"] == "Face ID configurado correctamente."
    assert account.get("/api/status").json()["face_enrolled"] is True


def test_recognizes_enrolled_person_with_different_photo(account, engine):
    assert enroll(account, engine, "person_a_1.jpg")["status"] == "success"
    url, info = start_login(account)
    steps = [s["key"] for s in info["steps"]]
    assert steps[0] == "center" and steps[-1] == "center_end" and len(steps) == 4
    state = drive(account, url, load("person_a_2.jpg"), engine)
    assert state["status"] == "success", state
    assert account.get("/api/me").json()["session"]["method"] == "face"


def test_rejects_different_person(account, engine):
    assert enroll(account, engine, "person_a_1.jpg")["status"] == "success"
    url, _ = start_login(account)
    state = drive(account, url, load("person_b.jpg"), engine)
    assert state["status"] == "failed" and state["reason"] == "not_recognized"
    assert state["message"].startswith("No se pudo reconocer tu rostro")
    assert account.get("/api/me").status_code == 401


def test_repeated_face_failures_lock_out(account, engine):
    assert enroll(account, engine)["status"] == "success"
    for _ in range(5):
        url, _ = start_login(account)
        state = drive(account, url, load("person_b.jpg"), engine)
    assert state.get("locked", 0) > 0
    assert account.post("/api/face/login/start").status_code == 429


def test_challenge_order_is_random(account, engine):
    assert enroll(account, engine)["status"] == "success"
    orders = set()
    for _ in range(12):
        _, info = start_login(account)
        orders.add(tuple(s["key"] for s in info["steps"]))
    assert len(orders) > 1


# --------------------------------------------------------------------------- anti-suplantación
def test_static_photo_replay_rejected(account, engine):
    """Mismo fotograma repetido (foto fija o vídeo congelado inyectado)."""
    assert enroll(account, engine)["status"] == "success"
    engine.pose = None  # orientación real, sin simular
    url, _ = start_login(account)
    state = drive(account, url, load("person_a_2.jpg"), None, noise=False, max_frames=40)
    assert state["status"] == "failed" and state["reason"] == "liveness_failed"


def test_photo_held_in_front_never_passes_movement(account, engine):
    """Una foto que se mueve (ruido + desplazamiento) no puede girar la cabeza en 3D."""
    assert enroll(account, engine)["status"] == "success"
    engine.pose = None
    url, _ = start_login(account)
    real = engine.real
    state = drive(account, url, load("person_a_2.jpg"), None, max_frames=40)
    engine_used = account.app.state.ctx.engine
    assert engine_used.real is real
    assert state["status"] != "success"


def test_face_swap_during_challenge_rejected(account, engine):
    """Empieza con la persona registrada y cambia a otra durante los movimientos."""
    assert enroll(account, engine)["status"] == "success"
    url, _ = start_login(account)
    a, b = load("person_a_2.jpg"), load("person_b.jpg")
    state = drive(account, url, a, engine, image_for_step=lambda s: a if s == "center" else b)
    assert state["status"] == "failed"
    assert account.get("/api/me").status_code == 401


def test_enrollment_rejects_identity_switch(account, engine):
    r = account.post("/api/face/enroll/start", json={"password": PASSWORD})
    url = f"/api/face/challenge/{r.json()['challenge_id']}/frame"
    a, b = load("person_a_1.jpg"), load("person_b.jpg")
    state = drive(account, url, a, engine, image_for_step=lambda s: a if s in ("center", "left") else b)
    assert state["status"] == "failed"
    assert account.get("/api/status").json()["face_enrolled"] is False


def test_multiple_faces_detected(account, engine):
    r = account.post("/api/face/enroll/start", json={"password": PASSWORD})
    url = f"/api/face/challenge/{r.json()['challenge_id']}/frame"
    a, b = load("person_a_1.jpg"), load("person_b.jpg")
    h = min(a.shape[0], b.shape[0])
    both = np.hstack([a[:h], b[:h]])
    engine.pose = (0.0, 0.56)
    st = account.post(url, content=jpeg(both), headers={"content-type": "image/jpeg"}).json()
    assert st["issue"] == "multiple_faces" and st["faces"] == 2


def test_no_face(account, engine):
    r = account.post("/api/face/enroll/start", json={"password": PASSWORD})
    url = f"/api/face/challenge/{r.json()['challenge_id']}/frame"
    blank = np.full((480, 640, 3), 120, np.uint8)
    st = account.post(url, content=jpeg(blank), headers={"content-type": "image/jpeg"}).json()
    assert st["issue"] == "no_face"


def test_dark_image_flagged(account, engine):
    r = account.post("/api/face/enroll/start", json={"password": PASSWORD})
    url = f"/api/face/challenge/{r.json()['challenge_id']}/frame"
    dark = (load("person_a_1.jpg").astype(np.float32) * 0.25).astype(np.uint8)
    engine.pose = (0.0, 0.56)
    st = account.post(url, content=jpeg(dark), headers={"content-type": "image/jpeg"}).json()
    assert st["issue"] in ("too_dark", "no_face")


def test_frame_validation(account, engine):
    r = account.post("/api/face/enroll/start", json={"password": PASSWORD})
    url = f"/api/face/challenge/{r.json()['challenge_id']}/frame"
    assert account.post(url, content=b"x", headers={"content-type": "text/plain"}).status_code == 415
    assert account.post(url, content=b"x" * 2_000_000, headers={"content-type": "image/jpeg"}).status_code == 413
    assert account.post(url, content=b"no-es-jpeg", headers={"content-type": "image/jpeg"}).status_code == 400
    assert account.post("/api/face/challenge/inexistente/frame", content=b"x",
                        headers={"content-type": "image/jpeg"}).status_code == 404


# --------------------------------------------------------------------------- almacenamiento seguro
def test_templates_encrypted_at_rest(app, account, engine):
    assert enroll(account, engine)["status"] == "success"
    ctx = app.state.ctx
    with ctx.db.connect() as con:
        row = con.execute("SELECT * FROM face_templates").fetchone()
    plain = ctx.load_templates(row["user_id"])
    assert plain.shape[1] == 128 and 5 <= len(plain) <= 15
    assert plain.astype(np.float32).tobytes()[:64] not in row["blob"]
    with pytest.raises(InvalidTag):
        ctx.cipher.decrypt(row["user_id"] + 1, row["blob"], 128)  # ligado al usuario
    tampered = bytearray(row["blob"])
    tampered[40] ^= 0xFF
    with pytest.raises(InvalidTag):
        ctx.cipher.decrypt(row["user_id"], bytes(tampered), 128)
    # no se guardan imágenes en disco
    assert not [p for p in ctx.settings.data_dir.rglob("*") if p.suffix.lower() in (".jpg", ".png", ".jpeg")]


def test_delete_face_requires_password_then_reenroll(account, engine):
    assert enroll(account, engine)["status"] == "success"
    account.post("/api/auth/login", json={"password": PASSWORD})
    assert account.post("/api/account/face/delete", json={"password": "mala"}).status_code == 401
    assert account.post("/api/account/face/delete", json={"password": PASSWORD}).status_code == 200
    assert account.post("/api/face/login/start").status_code == 409
    assert enroll(account, engine)["status"] == "success"


# --------------------------------------------------------------------------- orientación
def test_pose_estimation_geometry():
    frontal = np.array([[100, 100], [160, 100], [130, 135], [108, 165], [152, 165]], float)
    yaw, pitch, roll = estimate_pose(frontal)
    assert abs(yaw) < 0.01 and 0.5 < pitch < 0.6 and abs(roll) < 1
    turned = frontal.copy()
    turned[2, 0] += 18  # la nariz se desplaza hacia la derecha de la imagen = izquierda del usuario
    assert estimate_pose(turned)[0] > 0.25
    up = frontal.copy()
    up[2, 1] -= 8
    assert estimate_pose(up)[1] < pitch - 0.07
    # una rotación en el plano (foto inclinada) no cambia yaw ni pitch
    th = np.radians(20)
    rot = np.array([[np.cos(th), -np.sin(th)], [np.sin(th), np.cos(th)]])
    tilted = (frontal - frontal.mean(0)) @ rot.T + frontal.mean(0)
    y2, p2, r2 = estimate_pose(tilted)
    assert abs(y2 - yaw) < 1e-6 and abs(p2 - pitch) < 1e-6 and abs(r2 - 20) < 1e-6
