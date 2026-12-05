"""Alta inicial, inicio de sesión con contraseña y cierre de sesión."""
from __future__ import annotations

import time

from fastapi import APIRouter, Depends, HTTPException, Request, Response
from fastapi.concurrency import run_in_threadpool
from pydantic import BaseModel, Field

from ..context import (client_ip, ctx_of, is_loopback, lock_keys, locked_error, require_session,
                       set_session_cookie, user_agent)
from ..security import (PASSWORD_MAX, SESSION_COOKIE, hash_password, needs_rehash, validate_new_password,
                        verify_password)

router = APIRouter(prefix="/api")


class SetupBody(BaseModel):
    name: str = Field(min_length=1, max_length=60)
    password: str = Field(max_length=PASSWORD_MAX)


class LoginBody(BaseModel):
    password: str = Field(max_length=PASSWORD_MAX)


@router.get("/status")
def status(request: Request):
    ctx = ctx_of(request)
    user = ctx.get_user()
    sess = ctx.security.get_session(request.cookies.get(SESSION_COOKIE))
    return {
        "setup_required": user is None,
        "can_setup": user is None and (is_loopback(client_ip(request)) or ctx.settings.allow_remote_setup),
        "face_enrolled": bool(user and ctx.face_enrolled(user["id"])),
        "authenticated": sess is not None,
        "lock_remaining": ctx.security.lock_remaining(lock_keys(client_ip(request))),
    }


@router.post("/setup")
async def setup(body: SetupBody, request: Request, response: Response):
    ctx = ctx_of(request)
    ip = client_ip(request)
    if ctx.get_user() is not None:
        raise HTTPException(409, {"error": "already_configured", "message": "La cuenta ya está configurada."})
    if not (is_loopback(ip) or ctx.settings.allow_remote_setup):
        raise HTTPException(403, {"error": "setup_local_only",
                                  "message": "Por seguridad, crea la cuenta desde la propia PC (https://localhost)."})
    err = validate_new_password(body.password)
    if err:
        raise HTTPException(422, {"error": "weak_password", "message": err})
    name = " ".join(body.name.split())
    pw_hash = await run_in_threadpool(hash_password, body.password)
    now = time.time()
    with ctx.db.write() as con:
        if con.execute("SELECT 1 FROM users").fetchone():
            raise HTTPException(409, {"error": "already_configured", "message": "La cuenta ya está configurada."})
        cur = con.execute("INSERT INTO users(name,password_hash,created_at,password_changed_at) VALUES(?,?,?,?)",
                          (name, pw_hash, now, now))
        uid = cur.lastrowid
    ctx.security.log_event("account_created", uid, ip, user_agent(request))
    token = ctx.security.create_session(uid, ip, user_agent(request), "password")
    ctx.security.log_event("login_password_ok", uid, ip, user_agent(request))
    set_session_cookie(response, token, ctx.settings)
    return {"ok": True}


@router.post("/auth/login")
async def login(body: LoginBody, request: Request, response: Response):
    ctx = ctx_of(request)
    ip, ua = client_ip(request), user_agent(request)
    keys = lock_keys(ip)
    remaining = ctx.security.lock_remaining(keys)
    if remaining:
        raise locked_error(remaining)
    user = ctx.get_user()
    ok = await run_in_threadpool(verify_password, user["password_hash"] if user else None, body.password)
    if not ok or user is None:
        locked = ctx.security.register_failure(keys)
        ctx.security.log_event("login_password_fail", user["id"] if user else None, ip, ua)
        if locked:
            ctx.security.log_event("lockout", user["id"] if user else None, ip, ua, f"{locked}s")
            raise locked_error(locked)
        raise HTTPException(401, {"error": "invalid_credentials", "message": "Contraseña incorrecta."})
    if needs_rehash(user["password_hash"]):
        new_hash = await run_in_threadpool(hash_password, body.password)
        with ctx.db.write() as con:
            con.execute("UPDATE users SET password_hash=? WHERE id=?", (new_hash, user["id"]))
    ctx.security.reset_failures(keys)
    token = ctx.security.create_session(user["id"], ip, ua, "password")
    ctx.security.log_event("login_password_ok", user["id"], ip, ua)
    set_session_cookie(response, token, ctx.settings)
    return {"ok": True}


@router.post("/auth/logout")
def logout(request: Request, response: Response, sess=Depends(require_session)):
    ctx = ctx_of(request)
    ctx.security.destroy_session(request.cookies.get(SESSION_COOKIE))
    ctx.security.log_event("logout", sess.user_id, client_ip(request), user_agent(request))
    response.delete_cookie(SESSION_COOKIE, path="/")
    return {"ok": True}
