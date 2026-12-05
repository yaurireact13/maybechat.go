// PC: estación de cámara. Permite que el celular inicie sesión usando la cámara USB de la PC.
import { useState, type FormEvent } from "react";
import { api, ApiError, type ChallengeInfo, type FrameState } from "../lib/api";
import { navigate } from "../lib/router";
import { FaceScanner } from "../components/FaceScanner";
import { ArrowIcon, CheckIcon, PhoneIcon } from "../components/Icons";
import { Notice, Spinner } from "../components/ui";

type Phase = "code" | "confirm" | "scan" | "done" | "failed";

export function Station() {
  const [phase, setPhase] = useState<Phase>("code");
  const [code, setCode] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [challenge, setChallenge] = useState<ChallengeInfo | null>(null);
  const [message, setMessage] = useState("");

  async function claim(e: FormEvent) {
    e.preventDefault();
    if (code.length !== 6 || loading) return;
    setLoading(true);
    setError(null);
    try {
      setChallenge(await api.post<ChallengeInfo>("/api/remote/claim", { code }));
      setPhase("confirm");
    } catch (err) {
      setError((err as ApiError).message);
    } finally {
      setLoading(false);
    }
  }

  async function reject() {
    if (challenge) await api.post(`/api/face/challenge/${challenge.challenge_id}/cancel`).catch(() => undefined);
    reset();
  }

  function reset() {
    setChallenge(null);
    setCode("");
    setPhase("code");
  }

  function finish(st: FrameState) {
    setMessage(st.message);
    setPhase(st.status === "success" ? "done" : "failed");
  }

  return (
    <section className="card scan-card" aria-labelledby="station-title">
      <div className="card-head">
        <button className="icon-btn" type="button" onClick={() => navigate("login")} aria-label="Volver"><ArrowIcon /></button>
        <h1 id="station-title">Estación de cámara</h1>
      </div>

      {phase === "code" && (
        <>
          <div className="enroll-intro">
            <div className="auth-icon"><PhoneIcon width={26} height={26} /></div>
            <p>En tu celular abre esta misma dirección, elige <strong>«Usar la cámara de mi PC»</strong> y escribe aquí el código que aparece.</p>
          </div>
          <form className="form" onSubmit={claim} noValidate>
            <div className="field">
              <label htmlFor="code">Código de 6 dígitos</label>
              <div className="input-wrap">
                <input id="code" className="code-input" inputMode="numeric" autoComplete="one-time-code" maxLength={6}
                  value={code} onChange={(e) => setCode(e.target.value.replace(/\D/g, "").slice(0, 6))} autoFocus />
              </div>
            </div>
            {error && <Notice kind="error">{error}</Notice>}
            <button className="btn btn-primary" type="submit" disabled={code.length !== 6 || loading}>
              {loading ? <Spinner label="Comprobando" /> : "Continuar"}
            </button>
          </form>
        </>
      )}

      {phase === "confirm" && challenge?.requester && (
        <div className="result">
          <p>Solicitud de inicio de sesión desde:</p>
          <div className="device-card">
            <PhoneIcon /><div><strong>{challenge.requester.device}</strong><span className="muted small">IP {challenge.requester.ip}</span></div>
          </div>
          <p className="muted small">Continúa solo si eres tú quien está iniciando sesión en ese dispositivo.</p>
          <div className="stack">
            <button className="btn btn-primary" type="button" onClick={() => setPhase("scan")}>Sí, verificar mi rostro</button>
            <button className="btn btn-secondary" type="button" onClick={reject}>Rechazar</button>
          </div>
        </div>
      )}

      {phase === "scan" && challenge && (
        <FaceScanner start={() => Promise.resolve(challenge)} onFinish={finish}
          onStartError={(e) => { setMessage(e.message); setPhase("failed"); }} />
      )}

      {phase === "done" && (
        <div className="result result-success">
          <div className="success-mark"><CheckIcon width={36} height={36} /></div>
          <h2>Identidad verificada</h2>
          <p className="muted">{message}</p>
          <button className="btn btn-secondary" type="button" onClick={reset}>Listo</button>
        </div>
      )}

      {phase === "failed" && (
        <div className="result">
          <Notice kind="error">{message}</Notice>
          <button className="btn btn-primary" type="button" onClick={reset}>Volver a empezar</button>
        </div>
      )}
    </section>
  );
}
