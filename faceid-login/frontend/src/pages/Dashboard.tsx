import { useCallback, useEffect, useState, type FormEvent } from "react";
import { api, ApiError, type Me } from "../lib/api";
import { deviceName, formatDate, formatShort } from "../lib/format";
import { navigate } from "../lib/router";
import { ClockIcon, FaceIdIcon, KeyIcon, LogoutIcon, ShieldIcon, TrashIcon } from "../components/Icons";
import { Modal, Notice, PasswordField, Spinner } from "../components/ui";

const METHOD: Record<string, string> = { password: "Contraseña", face: "Face ID", remote: "Cámara de la PC" };

export function Dashboard({ onLogout }: { onLogout: () => void }) {
  const [me, setMe] = useState<Me | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [modal, setModal] = useState<"password" | "delete" | null>(null);
  const [flash, setFlash] = useState<string | null>(null);
  const [now, setNow] = useState(() => new Date());

  const load = useCallback(async () => {
    try {
      setMe(await api.get<Me>("/api/me"));
    } catch (e) {
      if ((e as ApiError).status === 401) onLogout();
      else setError((e as ApiError).message);
    }
  }, [onLogout]);

  useEffect(() => { load(); }, [load]);
  useEffect(() => {
    const t = setInterval(() => setNow(new Date()), 30_000);
    return () => clearInterval(t);
  }, []);

  async function logout() {
    await api.post("/api/auth/logout").catch(() => undefined);
    onLogout();
  }

  if (!me) {
    return <div className="center-page">{error ? <Notice kind="error">{error}</Notice> : <Spinner label="Cargando panel" />}</div>;
  }

  return (
    <div className="dashboard">
      <header className="dash-head">
        <div>
          <p className="muted">{new Intl.DateTimeFormat("es", { dateStyle: "full" }).format(now)}</p>
          <h1>Bienvenido, <span className="accent-text">{me.name}</span></h1>
          <p className="muted small">Sesión iniciada con {METHOD[me.session.method] ?? me.session.method} · {formatShort(me.session.created_at)}</p>
        </div>
        <button className="btn btn-secondary btn-inline" type="button" onClick={logout}>
          <LogoutIcon /> Cerrar sesión
        </button>
      </header>

      {flash && <Notice kind="success">{flash}</Notice>}

      <div className="grid">
        <article className="card tile">
          <div className="tile-head"><FaceIdIcon /><h2>Face ID</h2>
            <span className={`chip ${me.face.enrolled ? "chip-ok" : "chip-off"}`}><span className="chip-dot" />
              {me.face.enrolled ? "Activado" : "No configurado"}</span>
          </div>
          <p className="muted small">
            {me.face.enrolled && me.face.created_at
              ? `Registrado el ${formatDate(me.face.created_at)} · ${me.face.templates} plantillas cifradas`
              : "Configura Face ID para iniciar sesión con tu rostro."}
          </p>
          <div className="tile-actions">
            <button className="btn btn-primary btn-inline" type="button" onClick={() => navigate("enroll")}>
              {me.face.enrolled ? "Volver a registrar" : "Configurar Face ID"}
            </button>
            {me.face.enrolled && (
              <button className="btn btn-danger btn-inline" type="button" onClick={() => setModal("delete")}>
                <TrashIcon /> Eliminar
              </button>
            )}
          </div>
        </article>

        <article className="card tile">
          <div className="tile-head"><ClockIcon /><h2>Último acceso</h2></div>
          {me.last_access ? (
            <>
              <p className="big">{formatDate(me.last_access.ts)}</p>
              <p className="muted small">{me.last_access.event} · {me.last_access.ip}</p>
            </>
          ) : <p className="muted small">Este es tu primer acceso.</p>}
        </article>

        <article className="card tile">
          <div className="tile-head"><ShieldIcon /><h2>Seguridad</h2></div>
          <p className="muted small">Contraseña actualizada el {formatDate(me.password_changed_at)}.</p>
          <div className="tile-actions">
            <button className="btn btn-secondary btn-inline" type="button" onClick={() => setModal("password")}>
              <KeyIcon /> Cambiar contraseña
            </button>
          </div>
        </article>
      </div>

      <article className="card activity">
        <h2>Actividad reciente</h2>
        <ul className="events">
          {me.events.map((e, i) => (
            <li key={i} className={/fail|lockout/.test(e.event) ? "bad" : ""}>
              <span className="ev-dot" />
              <span className="ev-label">{e.label}</span>
              <span className="ev-meta">{deviceName(e.user_agent)} · {e.ip}</span>
              <time className="ev-time">{formatShort(e.ts)}</time>
            </li>
          ))}
        </ul>
      </article>

      {modal === "password" && (
        <ChangePassword onClose={() => setModal(null)} onDone={(m) => { setModal(null); setFlash(m); load(); }} />
      )}
      {modal === "delete" && (
        <DeleteFace onClose={() => setModal(null)} onDone={(m) => { setModal(null); setFlash(m); load(); }} />
      )}
    </div>
  );
}

function ChangePassword({ onClose, onDone }: { onClose: () => void; onDone: (msg: string) => void }) {
  const [current, setCurrent] = useState("");
  const [next, setNext] = useState("");
  const [confirm, setConfirm] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const valid = current && next.length >= 8 && next === confirm;

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (!valid) return;
    setLoading(true);
    setError(null);
    try {
      const r = await api.post<{ message: string }>("/api/account/password", { current_password: current, new_password: next });
      onDone(r.message);
    } catch (err) {
      setError((err as ApiError).message);
      setLoading(false);
    }
  }

  return (
    <Modal title="Cambiar contraseña" onClose={onClose}>
      <form className="form" onSubmit={submit} noValidate>
        <PasswordField label="Contraseña actual" value={current} onChange={setCurrent} autoFocus />
        <PasswordField label="Nueva contraseña" value={next} onChange={setNext} autoComplete="new-password" />
        {next.length > 0 && next.length < 8 && <p className="field-hint">Usa al menos 8 caracteres.</p>}
        <PasswordField label="Confirmar nueva contraseña" value={confirm} onChange={setConfirm} autoComplete="new-password" />
        {confirm.length > 0 && confirm !== next && <p className="field-hint error">Las contraseñas no coinciden.</p>}
        {error && <Notice kind="error">{error}</Notice>}
        <div className="row">
          <button className="btn btn-secondary" type="button" onClick={onClose}>Cancelar</button>
          <button className="btn btn-primary" type="submit" disabled={!valid || loading}>
            {loading ? <Spinner label="Guardando" /> : "Guardar"}
          </button>
        </div>
      </form>
    </Modal>
  );
}

function DeleteFace({ onClose, onDone }: { onClose: () => void; onDone: (msg: string) => void }) {
  const [password, setPassword] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (!password) return;
    setLoading(true);
    setError(null);
    try {
      const r = await api.post<{ message: string }>("/api/account/face/delete", { password });
      onDone(r.message);
    } catch (err) {
      setError((err as ApiError).message);
      setLoading(false);
    }
  }

  return (
    <Modal title="Eliminar Face ID" onClose={onClose}>
      <p className="muted">Se borrarán tus datos biométricos. Podrás seguir entrando con tu contraseña y volver a configurarlo cuando quieras.</p>
      <form className="form" onSubmit={submit} noValidate>
        <PasswordField label="Confirma tu contraseña" value={password} onChange={setPassword} autoFocus />
        {error && <Notice kind="error">{error}</Notice>}
        <div className="row">
          <button className="btn btn-secondary" type="button" onClick={onClose}>Cancelar</button>
          <button className="btn btn-danger" type="submit" disabled={!password || loading}>
            {loading ? <Spinner label="Eliminando" /> : "Eliminar Face ID"}
          </button>
        </div>
      </form>
    </Modal>
  );
}
