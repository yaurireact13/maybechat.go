import { useState, type FormEvent } from "react";
import { api, ApiError, type Status } from "../lib/api";
import { isMobile } from "../lib/format";
import { navigate } from "../lib/router";
import { FaceIdIcon, LockIcon, PhoneIcon } from "../components/Icons";
import { Notice, PasswordField, Spinner, useCountdown } from "../components/ui";

export function Login({ status, onAuthenticated }: { status: Status; onAuthenticated: () => void }) {
  const [password, setPassword] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [lock, setLock] = useState(status.lock_remaining);
  const left = useCountdown(lock);
  const mobile = isMobile();

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (!password || loading || left > 0) return;
    setLoading(true);
    setError(null);
    try {
      await api.post("/api/auth/login", { password });
      setPassword("");
      onAuthenticated();
    } catch (err) {
      const ae = err as ApiError;
      if (ae.code === "locked" && ae.retryAfter) setLock(ae.retryAfter);
      setError(ae.message);
    } finally {
      setLoading(false);
    }
  }

  return (
    <section className="card auth-card" aria-labelledby="login-title">
      <div className="auth-icon"><LockIcon width={26} height={26} /></div>
      <h1 id="login-title">Iniciar sesión</h1>
      <p className="muted">Accede con tu contraseña o con tu rostro.</p>

      <div className={`chip ${status.face_enrolled ? "chip-ok" : "chip-off"}`}>
        <span className="chip-dot" />
        {status.face_enrolled ? "Face ID activado" : "Face ID no configurado"}
      </div>

      <form onSubmit={submit} className="form" noValidate>
        <PasswordField label="Contraseña" value={password} onChange={setPassword} autoFocus={!mobile} />
        {left > 0 ? (
          <Notice kind="warning">Demasiados intentos fallidos. Espera {left} s para volver a intentarlo.</Notice>
        ) : error ? (
          <Notice kind="error">{error}</Notice>
        ) : null}
        <button className="btn btn-primary" type="submit" disabled={!password || loading || left > 0}>
          {loading ? <Spinner label="Verificando" /> : "Iniciar sesión"}
        </button>
      </form>

      <div className="divider"><span>o</span></div>

      <button className="btn btn-face" type="button" onClick={() => navigate("face")} disabled={left > 0}>
        <FaceIdIcon /> Acceder con Face ID
      </button>

      <div className="auth-links">
        <a href="#/enroll">Configurar Face ID</a>
        {mobile ? (
          <a href="#/remote"><PhoneIcon width={16} height={16} /> Usar la cámara de mi PC</a>
        ) : (
          <a href="#/station" title="Permite que tu celular inicie sesión usando la cámara USB de esta PC">
            Estación de cámara para el celular
          </a>
        )}
      </div>
    </section>
  );
}
