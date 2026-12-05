"""Contraseña, sesiones, protección de rutas, CSRF y bloqueo por intentos."""
import time

from app.security import SESSION_COOKIE

from .conftest import PASSWORD, make_settings, new_client


def test_status_initial(client):
    s = client.get("/api/status").json()
    assert s["setup_required"] is True and s["authenticated"] is False


def test_setup_only_once(account):
    r = account.post("/api/setup", json={"name": "Otro", "password": "OtraClave123"})
    assert r.status_code == 409


def test_setup_rejects_weak_password(client):
    r = client.post("/api/setup", json={"name": "Ana", "password": "123"})
    assert r.status_code == 422


def test_setup_is_local_only(tmp_path, engine):
    from app.main import create_app
    app = create_app(make_settings(tmp_path, allow_remote_setup=False), engine_factory=lambda: engine)
    c = new_client(app)  # TestClient no es 127.0.0.1
    assert c.get("/api/status").json()["can_setup"] is False
    assert c.post("/api/setup", json={"name": "Ana", "password": PASSWORD}).status_code == 403


def test_password_login_ok(account):
    r = account.post("/api/auth/login", json={"password": PASSWORD})
    assert r.status_code == 200
    cookie = r.headers["set-cookie"].lower()
    assert "httponly" in cookie and "secure" in cookie and "samesite=strict" in cookie
    me = account.get("/api/me").json()
    assert me["name"] == "Ana Pérez" and me["face"]["enrolled"] is False


def test_password_login_wrong(account):
    r = account.post("/api/auth/login", json={"password": "incorrecta"})
    assert r.status_code == 401
    assert r.json()["detail"]["message"] == "Contraseña incorrecta."
    assert account.get("/api/me").status_code == 401


def test_lockout_after_repeated_failures(account):
    codes = [account.post("/api/auth/login", json={"password": f"mala{i}"}).status_code for i in range(5)]
    assert codes[:4] == [401] * 4 and codes[4] == 429
    r = account.post("/api/auth/login", json={"password": PASSWORD})  # incluso la correcta queda bloqueada
    assert r.status_code == 429 and int(r.headers["retry-after"]) > 0


def test_routes_protected_and_logout(account):
    assert account.get("/api/me").status_code == 401
    assert account.post("/api/account/password", json={"current_password": "x", "new_password": "y"}).status_code == 401
    account.post("/api/auth/login", json={"password": PASSWORD})
    assert account.get("/api/me").status_code == 200
    assert account.post("/api/auth/logout").status_code == 200
    assert account.get("/api/me").status_code == 401


def test_forged_cookie_rejected(account):
    account.cookies.set(SESSION_COOKIE, "token-falso", domain="testserver.local")
    assert account.get("/api/me").status_code == 401


def test_csrf_header_required(app, account):
    from fastapi.testclient import TestClient
    raw = TestClient(app, base_url="https://testserver")
    assert raw.post("/api/auth/login", json={"password": PASSWORD}).status_code == 403
    r = account.post("/api/auth/login", json={"password": PASSWORD}, headers={"origin": "https://evil.example"})
    assert r.status_code == 403


def test_session_idle_expiry(app, account):
    account.post("/api/auth/login", json={"password": PASSWORD})
    ctx = app.state.ctx
    with ctx.db.write() as con:
        con.execute("UPDATE sessions SET last_seen=?", (time.time() - 3600,))
    assert account.get("/api/me").status_code == 401


def test_change_password_revokes_other_sessions(app, account):
    other = new_client(app)
    other.post("/api/auth/login", json={"password": PASSWORD})
    account.post("/api/auth/login", json={"password": PASSWORD})
    r = account.post("/api/account/password", json={"current_password": PASSWORD, "new_password": "NuevaClave-2027"})
    assert r.status_code == 200
    assert account.get("/api/me").status_code == 200
    assert other.get("/api/me").status_code == 401
    account.post("/api/auth/logout")
    assert account.post("/api/auth/login", json={"password": "NuevaClave-2027"}).status_code == 200


def test_security_headers(client):
    h = client.get("/api/status").headers
    assert "frame-ancestors 'none'" in h["content-security-policy"]
    assert h["x-content-type-options"] == "nosniff"
    assert h["cache-control"] == "no-store"
