"""Usar la cámara USB de la PC para iniciar sesión en el celular.

Un navegador del celular NO puede ver una cámara conectada a la PC. Por eso el
flujo se invierte de forma segura:

1. El celular solicita un código de 6 dígitos (válido 2 minutos, un solo uso).
2. En la PC (https://<ip-pc>:8443/#/station) escribes ese código; la PC muestra
   qué dispositivo lo solicitó y realiza la verificación facial con la cámara USB.
3. Si el rostro coincide y pasa la prueba de vida, el servidor aprueba la
   solicitud y SOLO el celular que la creó recibe la sesión (identificador secreto
   de 256 bits + misma IP).
"""
from __future__ import annotations

import re
import time

from fastapi import APIRouter, HTTPException, Request, Response
from fastapi.concurrency import run_in_threadpool
from pydantic import BaseModel, Field

from ..context import client_ip, ctx_of, locked_error, set_session_cookie, user_agent
from ..liveness import Challenge, login_steps

router = APIRouter(prefix="/api/remote")


class ClaimBody(BaseModel):
    code: str = Field(min_length=6, max_length=6)


def _device(ua: str) -> str:
    for pat, name in ((r"iPhone", "iPhone"), (r"iPad", "iPad"), (r"Android", "Android"), (r"Windows", "Windows"),
                      (r"Macintosh", "Mac"), (r"Linux", "Linux")):
        if re.search(pat, ua):
            browser = "Safari" if "Safari" in ua and "Chrome" not in ua and "CriOS" not in ua else (
                "Chrome" if "Chrome" in ua or "CriOS" in ua else ("Firefox" if "Firefox" in ua else "Navegador"))
            return f"{browser} en {name}"
    return "Dispositivo desconocido"


@router.post("/pair")
def pair(request: Request):
    ctx = ctx_of(request)
    ip = client_ip(request)
    remaining = ctx.security.lock_remaining(["user", f"ip:{ip}"])
    if remaining:
        raise locked_error(remaining)
    user = ctx.get_user()
    if user is None or not ctx.face_enrolled(user["id"]):
        raise HTTPException(409, {"error": "face_not_enrolled", "message": "No tienes Face ID configurado."})
    p = ctx.pairings.create(ip, user_agent(request))
    return {"pairing_id": p.id, "code": p.code, "expires_in": ctx.settings.pairing_ttl_seconds}


@router.get("/pair/{pid}")
def pair_status(pid: str, request: Request, response: Response):
    ctx = ctx_of(request)
    p = ctx.pairings.get(pid)
    if p is None or p.requester_ip != client_ip(request):
        raise HTTPException(404, {"error": "not_found", "message": "Solicitud no encontrada o expirada."})
    if p.status == "approved" and p.user_id is not None:
        p.status = "consumed"
        ua = user_agent(request)
        token = ctx.security.create_session(p.user_id, p.requester_ip, ua, "remote")
        set_session_cookie(response, token, ctx.settings)
        ctx.security.log_event("login_remote_ok", p.user_id, p.requester_ip, ua)
        return {"status": "approved"}
    return {"status": p.status, "message": p.message,
            "expires_in": max(0, int(p.expires_at - time.time()))}


@router.post("/pair/{pid}/cancel")
def pair_cancel(pid: str, request: Request):
    ctx = ctx_of(request)
    p = ctx.pairings.get(pid)
    if p and p.requester_ip == client_ip(request) and p.status in ("pending", "claimed"):
        p.status = "rejected"
    return {"ok": True}


@router.post("/claim")
async def claim(body: ClaimBody, request: Request):
    """Lo llama la PC (estación de cámara) con el código mostrado en el celular."""
    ctx = ctx_of(request)
    ip = client_ip(request)
    keys = [f"ip:{ip}", "pairing"]
    remaining = ctx.security.lock_remaining(keys)
    if remaining:
        raise locked_error(remaining)
    if not body.code.isdigit():
        raise HTTPException(422, {"error": "bad_code", "message": "El código debe tener 6 dígitos."})
    p = ctx.pairings.claim(body.code)
    if p is None:
        locked = ctx.security.register_failure(keys)
        if locked:
            raise locked_error(locked)
        raise HTTPException(404, {"error": "bad_code", "message": "Código incorrecto o expirado."})
    user = ctx.get_user()
    templates = await run_in_threadpool(ctx.load_templates, user["id"]) if user else None
    if templates is None:
        p.status = "failed"
        raise HTTPException(409, {"error": "face_not_enrolled", "message": "No tienes Face ID configurado."})
    await run_in_threadpool(lambda: ctx.engine)
    ch = ctx.challenges.add(Challenge("remote", login_steps(ctx.settings.login_challenge_steps), ctx.settings,
                                      ip, user["id"], templates=templates, pairing_id=p.id))
    return {"challenge_id": ch.id, "kind": ch.kind, "timeout": ch.timeout,
            "steps": [{"key": k, "done": False} for k in ch.steps],
            "requester": {"device": _device(p.requester_ua), "ip": p.requester_ip}}
