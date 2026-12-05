"""Face ID: inicio de sesión, registro facial y recepción de fotogramas en tiempo real."""
from __future__ import annotations

import time

from fastapi import APIRouter, HTTPException, Request, Response
from fastapi.concurrency import run_in_threadpool
from pydantic import BaseModel, Field

from ..context import client_ip, ctx_of, lock_keys, locked_error, set_session_cookie, user_agent
from ..liveness import ENROLL_STEPS, Challenge, login_steps
from ..security import PASSWORD_MAX, verify_password
from ..vision.engine import decode_jpeg

router = APIRouter(prefix="/api/face")

NOT_ENROLLED = {"error": "face_not_enrolled", "message": "No tienes Face ID configurado."}


class EnrollStart(BaseModel):
    password: str = Field(max_length=PASSWORD_MAX)


def _public(ch: Challenge) -> dict:
    return {"challenge_id": ch.id, "kind": ch.kind, "timeout": ch.timeout,
            "steps": [{"key": k, "done": False} for k in ch.steps]}


@router.post("/login/start")
async def login_start(request: Request):
    ctx = ctx_of(request)
    ip = client_ip(request)
    remaining = ctx.security.lock_remaining(lock_keys(ip))
    if remaining:
        raise locked_error(remaining)
    user = ctx.get_user()
    if user is None:
        raise HTTPException(409, {"error": "setup_required", "message": "Primero crea tu cuenta."})
    templates = await run_in_threadpool(ctx.load_templates, user["id"])
    if templates is None:
        raise HTTPException(409, NOT_ENROLLED)
    await run_in_threadpool(lambda: ctx.engine)  # precarga de modelos
    ch = ctx.challenges.add(Challenge("login", login_steps(ctx.settings.login_challenge_steps), ctx.settings,
                                      ip, user["id"], templates=templates))
    return _public(ch)


@router.post("/enroll/start")
async def enroll_start(body: EnrollStart, request: Request):
    """El registro facial SIEMPRE exige verificar primero la contraseña actual."""
    ctx = ctx_of(request)
    ip, ua = client_ip(request), user_agent(request)
    keys = lock_keys(ip)
    remaining = ctx.security.lock_remaining(keys)
    if remaining:
        raise locked_error(remaining)
    user = ctx.get_user()
    if user is None:
        raise HTTPException(409, {"error": "setup_required", "message": "Primero crea tu cuenta."})
    if not await run_in_threadpool(verify_password, user["password_hash"], body.password):
        locked = ctx.security.register_failure(keys)
        ctx.security.log_event("login_password_fail", user["id"], ip, ua, "configurar Face ID")
        if locked:
            raise locked_error(locked)
        raise HTTPException(401, {"error": "invalid_credentials", "message": "Contraseña incorrecta."})
    ctx.security.reset_failures(keys)
    await run_in_threadpool(lambda: ctx.engine)
    ch = ctx.challenges.add(Challenge("enroll", list(ENROLL_STEPS), ctx.settings, ip, user["id"]))
    return _public(ch)


@router.post("/challenge/{cid}/frame")
async def frame(cid: str, request: Request, response: Response):
    ctx = ctx_of(request)
    ip = client_ip(request)
    ch = ctx.challenges.get(cid, ip)
    if ch is None:
        raise HTTPException(404, {"error": "challenge_not_found", "message": "La verificación expiró. Vuelve a empezar."})
    if request.headers.get("content-type", "").split(";")[0].strip() != "image/jpeg":
        raise HTTPException(415, {"error": "bad_content_type", "message": "Se esperaba image/jpeg."})
    body = await request.body()
    if not body or len(body) > ctx.settings.max_frame_bytes:
        raise HTTPException(413, {"error": "frame_too_large", "message": "Fotograma inválido o demasiado grande."})

    now = time.time()
    if ch.status == "active" and ch.last_state and (now - ch.last_frame_at) * 1000 < ctx.settings.min_frame_interval_ms:
        return {**ch.last_state, "throttled": True}
    if ch.status != "active":
        return ch.last_state or {"status": ch.status, "reason": ch.reason}

    image = await run_in_threadpool(decode_jpeg, body)
    if image is None:
        raise HTTPException(400, {"error": "bad_image", "message": "No se pudo leer el fotograma."})
    analysis = await run_in_threadpool(ctx.engine.analyze, image)
    del image, body  # no se conservan imágenes
    state = ch.process(analysis, now)
    return _finalize(ctx, ch, state, request, response)


def _finalize(ctx, ch: Challenge, state: dict, request: Request, response: Response) -> dict:
    if ch.status == "active" or ch.finalized:
        return state
    ch.finalized = True
    ip, ua = client_ip(request), user_agent(request)
    keys = lock_keys(ip)
    if ch.status == "success":
        if ch.kind == "login":
            token = ctx.security.create_session(ch.user_id, ip, ua, "face")
            set_session_cookie(response, token, ctx.settings)
            ctx.security.reset_failures(keys)
            ctx.security.log_event("login_face_ok", ch.user_id, ip, ua)
            state["message"] = "Rostro reconocido. Bienvenido."
        elif ch.kind == "enroll":
            ctx.save_templates(ch.user_id, ch.enrollment_embeddings())
            ctx.security.log_event("face_enrolled", ch.user_id, ip, ua, f"{len(ch.enrollment_embeddings())} plantillas")
            state["message"] = "Face ID configurado correctamente."
        elif ch.kind == "remote":
            p = ctx.pairings.get(ch.pairing_id)
            if p and p.status == "claimed":
                p.status, p.user_id = "approved", ch.user_id
                ctx.security.reset_failures(keys)
                state["message"] = "Identidad verificada. Tu celular iniciará sesión en unos segundos."
            else:
                ch.status, ch.reason = "failed", "timeout"
                state.update(status="failed", reason="timeout", message="La solicitud del celular expiró.")
    else:
        if ch.kind == "remote":
            p = ctx.pairings.get(ch.pairing_id)
            if p and p.status == "claimed":
                p.status = "rejected" if ch.reason == "cancelled" else "failed"
                p.message = state.get("message", "")
        if ch.kind in ("login", "remote") and ch.reason in ("not_recognized", "liveness_failed"):
            locked = ctx.security.register_failure(keys)
            ctx.security.log_event("login_face_fail" if ch.kind == "login" else "remote_fail",
                                   ch.user_id, ip, ua, ch.reason)
            if locked:
                ctx.security.log_event("lockout", ch.user_id, ip, ua, f"{locked}s")
                state["locked"] = locked
    ch.last_state = state
    return state


@router.post("/challenge/{cid}/cancel")
def cancel(cid: str, request: Request, response: Response):
    ctx = ctx_of(request)
    ch = ctx.challenges.get(cid, client_ip(request))
    if ch is not None:
        ch.cancel()
        _finalize(ctx, ch, {"status": ch.status, "reason": ch.reason}, request, response)
        ctx.challenges.remove(cid)
    return {"ok": True}
