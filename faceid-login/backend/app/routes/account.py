"""Panel principal: datos del usuario, cambio de contraseña, gestión de Face ID y auditoría."""
from __future__ import annotations

import time

from fastapi import APIRouter, Depends, HTTPException, Request
from fastapi.concurrency import run_in_threadpool
from pydantic import BaseModel, Field

from ..context import client_ip, ctx_of, lock_keys, locked_error, require_session, user_agent
from ..security import PASSWORD_MAX, hash_password, validate_new_password, verify_password

router = APIRouter(prefix="/api")

EVENT_LABELS = {
    "account_created": "Cuenta creada",
    "login_password_ok": "Inicio de sesión con contraseña",
    "login_password_fail": "Contraseña incorrecta",
    "login_face_ok": "Inicio de sesión con Face ID",
    "login_face_fail": "Face ID rechazado",
    "login_remote_ok": "Inicio con la cámara de la PC",
    "remote_fail": "Verificación remota rechazada",
    "face_enrolled": "Face ID configurado",
    "face_deleted": "Face ID eliminado",
    "password_changed": "Contraseña cambiada",
    "logout": "Sesión cerrada",
    "lockout": "Bloqueo temporal por intentos fallidos",
}


class PasswordChange(BaseModel):
    current_password: str = Field(max_length=PASSWORD_MAX)
    new_password: str = Field(max_length=PASSWORD_MAX)


class PasswordConfirm(BaseModel):
    password: str = Field(max_length=PASSWORD_MAX)


async def _confirm_password(request: Request, user, password: str) -> None:
    ctx = ctx_of(request)
    ip = client_ip(request)
    keys = lock_keys(ip)
    remaining = ctx.security.lock_remaining(keys)
    if remaining:
        raise locked_error(remaining)
    if not await run_in_threadpool(verify_password, user["password_hash"], password):
        locked = ctx.security.register_failure(keys)
        ctx.security.log_event("login_password_fail", user["id"], ip, user_agent(request), "confirmación")
        if locked:
            raise locked_error(locked)
        raise HTTPException(401, {"error": "invalid_credentials", "message": "Contraseña incorrecta."})
    ctx.security.reset_failures(keys)


@router.get("/me")
def me(request: Request, sess=Depends(require_session)):
    ctx = ctx_of(request)
    user = ctx.get_user_by_id(sess.user_id)
    with ctx.db.connect() as con:
        logins = con.execute(
            "SELECT ts, event, ip FROM access_events WHERE user_id=? AND event IN "
            "('login_password_ok','login_face_ok','login_remote_ok') ORDER BY id DESC LIMIT 2",
            (sess.user_id,),
        ).fetchall()
        events = con.execute(
            "SELECT ts, event, ip, user_agent FROM access_events WHERE user_id=? ORDER BY id DESC LIMIT 15",
            (sess.user_id,),
        ).fetchall()
    previous = logins[1] if len(logins) > 1 else None
    face = ctx.face_enrolled(sess.user_id)
    return {
        "name": user["name"],
        "session": {"created_at": sess.created_at, "method": sess.method},
        "last_access": ({"ts": previous["ts"], "event": EVENT_LABELS.get(previous["event"], previous["event"]),
                         "ip": previous["ip"]} if previous else None),
        "face": {"enrolled": bool(face), "created_at": face["created_at"] if face else None,
                 "templates": face["count"] if face else 0},
        "password_changed_at": user["password_changed_at"],
        "events": [{"ts": e["ts"], "event": e["event"], "label": EVENT_LABELS.get(e["event"], e["event"]),
                    "ip": e["ip"], "user_agent": e["user_agent"]} for e in events],
    }


@router.post("/account/password")
async def change_password(body: PasswordChange, request: Request, sess=Depends(require_session)):
    ctx = ctx_of(request)
    user = ctx.get_user_by_id(sess.user_id)
    await _confirm_password(request, user, body.current_password)
    err = validate_new_password(body.new_password)
    if err:
        raise HTTPException(422, {"error": "weak_password", "message": err})
    if body.new_password == body.current_password:
        raise HTTPException(422, {"error": "same_password", "message": "La nueva contraseña debe ser distinta."})
    new_hash = await run_in_threadpool(hash_password, body.new_password)
    with ctx.db.write() as con:
        con.execute("UPDATE users SET password_hash=?, password_changed_at=? WHERE id=?",
                    (new_hash, time.time(), sess.user_id))
    ctx.security.destroy_all_sessions(sess.user_id, except_hash=sess.token_hash)
    ctx.security.log_event("password_changed", sess.user_id, client_ip(request), user_agent(request))
    return {"ok": True, "message": "Contraseña actualizada. Se cerraron las demás sesiones."}


@router.post("/account/face/delete")
async def delete_face(body: PasswordConfirm, request: Request, sess=Depends(require_session)):
    ctx = ctx_of(request)
    user = ctx.get_user_by_id(sess.user_id)
    await _confirm_password(request, user, body.password)
    ctx.delete_templates(sess.user_id)
    ctx.security.log_event("face_deleted", sess.user_id, client_ip(request), user_agent(request))
    return {"ok": True, "message": "Face ID eliminado. Tus datos biométricos se borraron."}
