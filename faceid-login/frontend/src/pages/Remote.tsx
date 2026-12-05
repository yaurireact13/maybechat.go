// Celular: inicia sesión verificando el rostro con la cámara USB de la PC.
import { useEffect, useRef, useState } from "react";
import { api, ApiError } from "../lib/api";
import { navigate } from "../lib/router";
import { ArrowIcon } from "../components/Icons";
import { Notice, Spinner, useCountdown } from "../components/ui";

interface Pair { pairing_id: string; code: string; expires_in: number }

const TEXT: Record<string, string> = {
  failed: "La verificación en la PC no fue válida.",
  rejected: "La solicitud fue rechazada en la PC.",
  expired: "El código expiró.",
};

export function Remote({ onAuthenticated }: { onAuthenticated: () => void }) {
  const [pair, setPair] = useState<Pair | null>(null);
  const [status, setStatus] = useState("pending");
  const [error, setError] = useState<string | null>(null);
  const [n, setN] = useState(0);
  const left = useCountdown(pair?.expires_in ?? 0);
  const pairRef = useRef<Pair | null>(null);

  useEffect(() => {
    let alive = true;
    setPair(null);
    setStatus("pending");
    setError(null);
    api.post<Pair>("/api/remote/pair")
      .then((p) => { if (alive) { setPair(p); pairRef.current = p; } })
      .catch((e: ApiError) => alive && setError(e.message));
    return () => {
      alive = false;
      const p = pairRef.current;
      if (p) api.post(`/api/remote/pair/${p.pairing_id}/cancel`).catch(() => undefined);
      pairRef.current = null;
    };
  }, [n]);

  useEffect(() => {
    if (!pair) return;
    let alive = true;
    const t = setInterval(async () => {
      try {
        const r = await api.get<{ status: string }>(`/api/remote/pair/${pair.pairing_id}`);
        if (!alive) return;
        setStatus(r.status);
        if (r.status === "approved") {
          pairRef.current = null;
          clearInterval(t);
          onAuthenticated();
        } else if (["failed", "rejected", "expired", "consumed"].includes(r.status)) {
          pairRef.current = null;
          clearInterval(t);
        }
      } catch (e) {
        if (alive) { setError((e as ApiError).message); clearInterval(t); }
      }
    }, 1500);
    return () => { alive = false; clearInterval(t); };
  }, [pair, onAuthenticated]);

  const ended = TEXT[status];

  return (
    <section className="card auth-card" aria-labelledby="remote-title">
      <div className="card-head">
        <button className="icon-btn" type="button" onClick={() => navigate("login")} aria-label="Volver"><ArrowIcon /></button>
        <h1 id="remote-title">Usar la cámara de mi PC</h1>
      </div>
      {error ? (
        <>
          <Notice kind="error">{error}</Notice>
          <button className="btn btn-secondary" type="button" onClick={() => setN((x) => x + 1)}>Reintentar</button>
        </>
      ) : !pair ? (
        <Spinner label="Generando código" />
      ) : ended ? (
        <>
          <Notice kind="error">{ended}</Notice>
          <button className="btn btn-primary" type="button" onClick={() => setN((x) => x + 1)}>Generar un código nuevo</button>
        </>
      ) : (
        <>
          <ol className="remote-steps">
            <li>En tu PC abre <strong>{window.location.host}</strong> y entra en <em>Estación de cámara para el celular</em>.</li>
            <li>Escribe este código:</li>
          </ol>
          <div className="code-display" aria-label={`Código ${pair.code.split("").join(" ")}`}>
            {pair.code.split("").map((d, i) => <span key={i}>{d}</span>)}
          </div>
          <p className="muted small center">
            {status === "claimed" ? "Verificando tu rostro en la PC…" : `Esperando… el código caduca en ${left} s`}
          </p>
          <div className="center"><Spinner label="Esperando verificación" /></div>
        </>
      )}
    </section>
  );
}
