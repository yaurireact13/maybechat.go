"""Arranque del servidor FACE ID LOGIN.

    python run.py                # HTTPS en el puerto 8443, accesible desde la red local
    python run.py --local        # solo esta PC (127.0.0.1)
    python run.py --http         # sin HTTPS (solo para desarrollo en localhost)
"""
from __future__ import annotations

import argparse
import logging
import os
import sys

import uvicorn

from app.certs import ensure_certificate, local_ips
from app.config import Settings
from app.main import create_app
from app.vision.models import ensure_models


def main() -> None:
    ap = argparse.ArgumentParser(description="FACE ID LOGIN")
    ap.add_argument("--port", type=int, default=int(os.environ.get("FACEID_PORT", 8443)))
    ap.add_argument("--local", action="store_true", help="escuchar solo en 127.0.0.1")
    ap.add_argument("--http", action="store_true", help="sin HTTPS (solo localhost)")
    args = ap.parse_args()

    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
    settings = Settings()
    settings.ensure_dirs()

    print("\n  FACE ID LOGIN\n  Verificando modelos de reconocimiento facial...")
    ensure_models(settings.models_dir)

    host = "127.0.0.1" if (args.local or args.http) else "0.0.0.0"
    ssl = {}
    scheme = "http"
    if not args.http:
        cert, key = ensure_certificate(settings.data_dir / "certs")
        ssl = {"ssl_certfile": str(cert), "ssl_keyfile": str(key)}
        scheme = "https"
    else:
        os.environ["FACEID_COOKIE_SECURE"] = "0"
        settings.cookie_secure = False

    if not settings.frontend_dist.exists():
        print("  AVISO: no se encontró frontend/dist. Ejecuta 'npm install' y 'npm run build' en frontend/.")

    print(f"\n  En esta PC:      {scheme}://localhost:{args.port}")
    if host == "0.0.0.0":
        for ip in local_ips():
            print(f"  En tu celular:   {scheme}://{ip}:{args.port}   (misma red Wi-Fi)")
    print("  Detener: Ctrl+C\n")

    app = create_app(settings)
    uvicorn.run(app, host=host, port=args.port, log_level="info", server_header=False, **ssl)


if __name__ == "__main__":
    sys.exit(main())
