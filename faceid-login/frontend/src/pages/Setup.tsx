import { useState, type FormEvent } from "react";
import { api, ApiError, type Status } from "../lib/api";
import { UserIcon } from "../components/Icons";
import { Notice, PasswordField, Spinner } from "../components/ui";

export function Setup({ status, onDone }: { status: Status; onDone: () => void }) {
  const [name, setName] = useState("");
  const [password, setPassword] = useState("");
  const [confirm, setConfirm] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const mismatch = confirm.length > 0 && confirm !== password;
  const short = password.length > 0 && password.length < 8;

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (!name.trim() || password.length < 8 || password !== confirm) return;
    setLoading(true);
    setError(null);
    try {
      await api.post("/api/setup", { name: name.trim(), password });
      onDone();
    } catch (err) {
      setError((err as ApiError).message);
    } finally {
      setLoading(false);
    }
  }

  return (
    <section className="card auth-card" aria-labelledby="setup-title">
      <div className="auth-icon"><UserIcon width={26} height={26} /></div>
      <h1 id="setup-title">Crear tu cuenta</h1>
      <p className="muted">Primer inicio. Define tu nombre y una contraseña segura.</p>
      {!status.can_setup ? (
        <Notice kind="warning">
          Por seguridad, la cuenta solo puede crearse desde la propia PC. Abre <strong>https://localhost:8443</strong> en el
          equipo donde se ejecuta el servidor.
        </Notice>
      ) : (
        <form className="form" onSubmit={submit} noValidate>
          <div className="field">
            <label htmlFor="name">Nombre</label>
            <div className="input-wrap">
              <input id="name" value={name} onChange={(e) => setName(e.target.value)} maxLength={60}
                autoComplete="name" autoFocus required />
            </div>
          </div>
          <PasswordField label="Contraseña" value={password} onChange={setPassword} autoComplete="new-password" />
          {short && <p className="field-hint">Usa al menos 8 caracteres.</p>}
          <PasswordField label="Confirmar contraseña" value={confirm} onChange={setConfirm} autoComplete="new-password" />
          {mismatch && <p className="field-hint error">Las contraseñas no coinciden.</p>}
          {error && <Notice kind="error">{error}</Notice>}
          <button className="btn btn-primary" type="submit"
            disabled={loading || !name.trim() || password.length < 8 || password !== confirm}>
            {loading ? <Spinner label="Creando" /> : "Crear cuenta"}
          </button>
        </form>
      )}
    </section>
  );
}
