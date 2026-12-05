"""Cifrado de plantillas biométricas con AES-256-GCM.

La clave maestra se obtiene, en este orden:
1. Variable de entorno FACEID_MASTER_KEY (32 bytes en base64).
2. Archivo data/master.key. En Windows se protege con DPAPI (ligado a tu usuario
   de Windows): copiar el archivo a otra cuenta o PC no permite descifrarlo.
"""
from __future__ import annotations

import base64
import logging
import os
from pathlib import Path

import numpy as np
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

log = logging.getLogger("faceid.crypto")

_MAGIC_DPAPI = b"FIDK-DPAPI1\n"
_MAGIC_RAW = b"FIDK-RAW1\n"


# --------------------------------------------------------------------------- DPAPI (Windows)
def _dpapi(data: bytes, protect: bool) -> bytes:
    import ctypes
    from ctypes import wintypes

    class BLOB(ctypes.Structure):
        _fields_ = [("cbData", wintypes.DWORD), ("pbData", ctypes.POINTER(ctypes.c_char))]

    crypt32 = ctypes.windll.crypt32
    kernel32 = ctypes.windll.kernel32
    buf = ctypes.create_string_buffer(data, len(data))
    blob_in = BLOB(len(data), ctypes.cast(buf, ctypes.POINTER(ctypes.c_char)))
    blob_out = BLOB()
    fn = crypt32.CryptProtectData if protect else crypt32.CryptUnprotectData
    ok = fn(ctypes.byref(blob_in), None, None, None, None, 0x1, ctypes.byref(blob_out))  # 0x1 = UI_FORBIDDEN
    if not ok:
        raise OSError("DPAPI falló (código %d)" % kernel32.GetLastError())
    try:
        return ctypes.string_at(blob_out.pbData, blob_out.cbData)
    finally:
        kernel32.LocalFree(blob_out.pbData)


def load_master_key(data_dir: Path) -> bytes:
    env = os.environ.get("FACEID_MASTER_KEY")
    if env:
        key = base64.b64decode(env)
        if len(key) != 32:
            raise ValueError("FACEID_MASTER_KEY debe ser de 32 bytes en base64")
        return key

    path = Path(data_dir) / "master.key"
    if path.exists():
        raw = path.read_bytes()
        if raw.startswith(_MAGIC_DPAPI):
            return _dpapi(raw[len(_MAGIC_DPAPI):], protect=False)
        if raw.startswith(_MAGIC_RAW):
            return raw[len(_MAGIC_RAW):]
        raise ValueError("Formato de master.key desconocido")

    key = AESGCM.generate_key(bit_length=256)
    if os.name == "nt":
        try:
            path.write_bytes(_MAGIC_DPAPI + _dpapi(key, protect=True))
            log.info("Clave maestra creada y protegida con DPAPI de Windows")
            return key
        except Exception as exc:  # pragma: no cover - solo Windows
            log.warning("No se pudo usar DPAPI (%s); se guarda la clave sin envolver", exc)
    path.write_bytes(_MAGIC_RAW + key)
    try:
        os.chmod(path, 0o600)
    except OSError:
        pass
    return key


# --------------------------------------------------------------------------- Plantillas
class TemplateCipher:
    def __init__(self, key: bytes):
        self._aead = AESGCM(key)

    @staticmethod
    def _aad(user_id: int) -> bytes:
        return f"faceid:user:{user_id}:templates:v1".encode()

    def encrypt(self, user_id: int, embeddings: np.ndarray) -> bytes:
        arr = np.ascontiguousarray(embeddings, dtype=np.float32)
        nonce = os.urandom(12)
        return nonce + self._aead.encrypt(nonce, arr.tobytes(), self._aad(user_id))

    def decrypt(self, user_id: int, blob: bytes, dim: int) -> np.ndarray:
        nonce, ct = blob[:12], blob[12:]
        plain = self._aead.decrypt(nonce, ct, self._aad(user_id))  # lanza InvalidTag si se manipuló
        return np.frombuffer(plain, dtype=np.float32).reshape(-1, dim).copy()
