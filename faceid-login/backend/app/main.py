"""Fábrica de la aplicación FastAPI."""
from __future__ import annotations

import logging
from urllib.parse import urlsplit

from fastapi import FastAPI, Request
from fastapi.exceptions import HTTPException
from fastapi.responses import JSONResponse
from fastapi.staticfiles import StaticFiles

from . import __version__
from .config import Settings
from .context import AppContext, PairingStore
from .crypto import TemplateCipher, load_master_key
from .db import Database
from .routes import account, auth, face, remote
from .security import CSRF_HEADER, Security

log = logging.getLogger("faceid")

CSP = ("default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data: blob:; "
       "media-src 'self' blob: mediastream:; connect-src 'self'; font-src 'self'; object-src 'none'; "
       "base-uri 'none'; form-action 'self'; frame-ancestors 'none'")


def default_engine_factory(settings: Settings):
    def factory():
        from .vision.engine import FaceEngine
        from .vision.models import ensure_models
        paths = ensure_models(settings.models_dir)
        return FaceEngine(paths["detector"], paths["recognizer"], settings.detector_score)
    return factory


def create_app(settings: Settings | None = None, engine_factory=None) -> FastAPI:
    settings = settings or Settings()
    settings.ensure_dirs()
    db = Database(settings.db_path)
    ctx = AppContext(
        settings=settings,
        db=db,
        security=Security(db, settings),
        cipher=TemplateCipher(load_master_key(settings.data_dir)),
        engine_factory=engine_factory or default_engine_factory(settings),
        pairings=PairingStore(settings.pairing_ttl_seconds),
    )

    app = FastAPI(title="FACE ID LOGIN", version=__version__, docs_url=None, redoc_url=None, openapi_url=None)
    app.state.ctx = ctx

    @app.middleware("http")
    async def guard(request: Request, call_next):
        path = request.url.path
        if path.startswith("/api/") and request.method not in ("GET", "HEAD", "OPTIONS"):
            # Protección CSRF: cabecera personalizada (no enviable desde otro origen sin CORS)
            # + comprobación de Origin cuando el navegador la envía. Cookies SameSite=Strict.
            if request.headers.get(CSRF_HEADER) != "1":
                return JSONResponse({"detail": {"error": "csrf", "message": "Solicitud rechazada."}}, status_code=403)
            origin = request.headers.get("origin")
            if origin and urlsplit(origin).netloc != request.headers.get("host"):
                return JSONResponse({"detail": {"error": "csrf", "message": "Origen no permitido."}}, status_code=403)
        response = await call_next(request)
        h = response.headers
        h["X-Content-Type-Options"] = "nosniff"
        h["X-Frame-Options"] = "DENY"
        h["Referrer-Policy"] = "no-referrer"
        h["Permissions-Policy"] = "camera=(self), microphone=(), geolocation=()"
        h["Cross-Origin-Opener-Policy"] = "same-origin"
        h["Content-Security-Policy"] = CSP
        if path.startswith("/api/"):
            h["Cache-Control"] = "no-store"
        return response

    @app.exception_handler(HTTPException)
    async def http_error(_: Request, exc: HTTPException):
        detail = exc.detail if isinstance(exc.detail, dict) else {"error": "error", "message": str(exc.detail)}
        return JSONResponse({"detail": detail}, status_code=exc.status_code, headers=exc.headers)

    @app.get("/api/health")
    def health():
        return {"ok": True, "version": __version__}

    for r in (auth.router, account.router, face.router, remote.router):
        app.include_router(r)

    if settings.frontend_dist.exists():
        app.mount("/", StaticFiles(directory=settings.frontend_dist, html=True), name="frontend")
    else:
        @app.get("/")
        def no_frontend():
            return JSONResponse({"message": "Frontend no compilado. Ejecuta 'npm run build' en frontend/."})

    return app
