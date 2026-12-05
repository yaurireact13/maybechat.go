"""Celular que usa la cámara USB de la PC mediante código de emparejamiento."""
from .conftest import drive, enroll, load, new_client


def test_remote_pairing_requires_enrollment(account):
    r = account.post("/api/remote/pair")
    assert r.status_code == 409


def test_remote_pairing_full_flow(app, account, engine):
    assert enroll(account, engine)["status"] == "success"
    phone, station = new_client(app), new_client(app)
    p = phone.post("/api/remote/pair").json()
    assert len(p["code"]) == 6
    assert phone.get(f"/api/remote/pair/{p['pairing_id']}").json()["status"] == "pending"

    c = station.post("/api/remote/claim", json={"code": p["code"]})
    assert c.status_code == 200, c.text
    assert "requester" in c.json()
    assert phone.get(f"/api/remote/pair/{p['pairing_id']}").json()["status"] == "claimed"
    # el mismo código no puede reutilizarse
    assert station.post("/api/remote/claim", json={"code": p["code"]}).status_code == 404

    state = drive(station, f"/api/face/challenge/{c.json()['challenge_id']}/frame", load("person_a_2.jpg"), engine)
    assert state["status"] == "success", state
    assert station.get("/api/me").status_code == 401  # la PC NO recibe sesión

    r = phone.get(f"/api/remote/pair/{p['pairing_id']}")
    assert r.json()["status"] == "approved"
    assert phone.get("/api/me").json()["session"]["method"] == "remote"
    assert phone.get(f"/api/remote/pair/{p['pairing_id']}").json()["status"] == "consumed"


def test_remote_rejects_other_face(app, account, engine):
    assert enroll(account, engine)["status"] == "success"
    phone, station = new_client(app), new_client(app)
    p = phone.post("/api/remote/pair").json()
    c = station.post("/api/remote/claim", json={"code": p["code"]}).json()
    state = drive(station, f"/api/face/challenge/{c['challenge_id']}/frame", load("person_b.jpg"), engine)
    assert state["status"] == "failed"
    assert phone.get(f"/api/remote/pair/{p['pairing_id']}").json()["status"] == "failed"
    assert phone.get("/api/me").status_code == 401


def test_remote_bad_codes_lock(app, account, engine):
    assert enroll(account, engine)["status"] == "success"
    station = new_client(app)
    codes = [station.post("/api/remote/claim", json={"code": f"{i:06d}"}).status_code for i in range(5)]
    assert 429 in codes


def test_pairing_id_is_secret(app, account, engine):
    assert enroll(account, engine)["status"] == "success"
    phone = new_client(app)
    phone.post("/api/remote/pair")
    assert phone.get("/api/remote/pair/adivinado").status_code == 404
