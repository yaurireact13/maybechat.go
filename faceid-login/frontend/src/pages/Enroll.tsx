import { useState, type FormEvent } from "react";
import { api, ApiError, type ChallengeInfo, type FrameState } from "../lib/api";
import { navigate } from "../lib/router";
import { FaceScanner } from "../components/FaceScanner";
import { ArrowIcon, CheckIcon, FaceIdIcon, ShieldIcon } from "../components/Icons";
import { Notice, PasswordField, Spinner } from "../components/ui";

type Phase = "password" | "scan" | "done" | "failed";

export function Enroll({ authenticated }: { authenticated: boolean }) {
  const [phase, setPhase] = useState<Phase>("password");
  const [password, setPassword] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [challenge, setChallenge] = useState<ChallengeInfo | null>(null);
  const [failure, setFailure] = useState("");

  async function verify(e: FormEvent) {
    e.preventDefault();
    if (!password || loading) return;
    setLoading(true);
    setError(null);
    try {
      const ch = await api.post<ChallengeInfo>("/api/face/enroll/start", { password });
      setPassword("");
      setChallenge(ch);
      setPhase("scan");
    } catch (err) {
      setError((err as ApiError).message);
    } finally {
      setLoading(false);
    }
  }

  function finish(st: FrameState) {
    if (st.status === "success") setPhase("done");
    else {
      setFailure(st.message);
      setPhase("failed");
    }
  }

  const back = () => navigate(authenticated ? "dashboard" : "login");

  return (
    <section className="card scan-card" aria-labelledby="enroll-title">
      <div className="card-head">
        <button className="icon-btn" type="button" onClick={back} aria-label="Volver"><ArrowIcon /></button>
        <h1 id="enroll-title">Configurar Face ID</h1>
      </div>

      {phase === "password" && (
        <>
          <div className="enroll-intro">
            <div className="auth-icon"><ShieldIcon width={26} height={26} /></div>
            <p>Para proteger tu cuenta, confirma tu contraseña actual antes de registrar tu rostro.</p>
          </div>
          <form className="form" onSubmit={verify} noValidate>
            <PasswordField label="Contraseña actual" value={password} onChange={setPassword} autoFocus />
            {error && <Notice kind="error">{error}</Notice>}
            <button className="btn btn-primary" type="submit" disabled={!password || loading}>
              {loading ? <Spinner label="Verificando" /> : "Verificar y continuar"}
            </button>
          </form>
          <ul className="tips">
            <li>Colócate frente a la cámara, a unos 40–60 cm, con luz frontal.</li>
            <li>Asegúrate de que solo aparezca tu rostro.</li>
            <li>Sigue las indicaciones: frente, izquierda, derecha, arriba y frente.</li>
            <li>No se guardan fotografías: solo una representación matemática cifrada.</li>
          </ul>
        </>
      )}

      {phase === "scan" && challenge && (
        <FaceScanner start={() => Promise.resolve(challenge)} onFinish={finish} showSteps
          onStartError={(e) => { setFailure(e.message); setPhase("failed"); }} />
      )}

      {phase === "done" && (
        <div className="result result-success">
          <div className="success-mark"><CheckIcon width={36} height={36} /></div>
          <h2>Face ID configurado correctamente</h2>
          <p className="muted">Ya puedes iniciar sesión con tu rostro.</p>
          <div className="stack">
            {authenticated ? (
              <button className="btn btn-primary" type="button" onClick={() => navigate("dashboard")}>Volver al panel</button>
            ) : (
              <button className="btn btn-face" type="button" onClick={() => navigate("face")}>
                <FaceIdIcon /> Probar Face ID
              </button>
            )}
            {!authenticated && (
              <button className="btn btn-secondary" type="button" onClick={() => navigate("login")}>Ir al inicio</button>
            )}
          </div>
        </div>
      )}

      {phase === "failed" && (
        <div className="result">
          <Notice kind="error">{failure || "No se pudo completar el registro."}</Notice>
          <p className="muted small">Tu configuración anterior, si existía, no se modificó.</p>
          <div className="stack">
            <button className="btn btn-primary" type="button" onClick={() => { setChallenge(null); setPhase("password"); }}>
              Intentar de nuevo
            </button>
            <button className="btn btn-secondary" type="button" onClick={back}>Cancelar</button>
          </div>
        </div>
      )}
    </section>
  );
}
