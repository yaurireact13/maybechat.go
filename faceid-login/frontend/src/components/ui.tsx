import { useEffect, useId, useRef, useState, type ReactNode } from "react";
import { AlertIcon, CheckIcon, EyeIcon, EyeOffIcon, MoonIcon, SunIcon } from "./Icons";
import { useTheme } from "../lib/theme";

export function Shell({ children, wide = false }: { children: ReactNode; wide?: boolean }) {
  const [theme, toggle] = useTheme();
  return (
    <div className="shell">
      <header className="topbar">
        <a className="brand" href="#/" aria-label="FACE ID LOGIN, inicio">
          <span className="brand-mark" aria-hidden="true" />
          <span>FACE ID LOGIN</span>
        </a>
        <button className="icon-btn" onClick={toggle} type="button"
          aria-label={theme === "dark" ? "Cambiar a modo claro" : "Cambiar a modo oscuro"}>
          {theme === "dark" ? <SunIcon /> : <MoonIcon />}
        </button>
      </header>
      <main className={wide ? "content content-wide" : "content"}>{children}</main>
    </div>
  );
}

export function Notice({ kind, children }: { kind: "error" | "success" | "info" | "warning"; children: ReactNode }) {
  return (
    <div className={`notice notice-${kind}`} role={kind === "error" ? "alert" : "status"}>
      {kind === "success" ? <CheckIcon /> : <AlertIcon />}
      <div>{children}</div>
    </div>
  );
}

export function PasswordField({ label, value, onChange, autoComplete = "current-password", autoFocus, id }: {
  label: string; value: string; onChange: (v: string) => void; autoComplete?: string; autoFocus?: boolean; id?: string;
}) {
  const [show, setShow] = useState(false);
  const generated = useId();
  const fid = id ?? generated;
  return (
    <div className="field">
      <label htmlFor={fid}>{label}</label>
      <div className="input-wrap">
        <input id={fid} type={show ? "text" : "password"} value={value} autoComplete={autoComplete}
          autoFocus={autoFocus} onChange={(e) => onChange(e.target.value)} maxLength={128} required
          spellCheck={false} autoCapitalize="off" />
        <button type="button" className="input-action" onClick={() => setShow((s) => !s)}
          aria-label={show ? "Ocultar contraseña" : "Mostrar contraseña"} aria-pressed={show}>
          {show ? <EyeOffIcon /> : <EyeIcon />}
        </button>
      </div>
    </div>
  );
}

export function Spinner({ label }: { label?: string }) {
  return <span className="spinner" role="status" aria-label={label ?? "Cargando"} />;
}

export function Modal({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const d = ref.current;
    if (d && !d.open) d.showModal();
    return () => d?.close();
  }, []);
  return (
    <dialog ref={ref} className="modal" onCancel={(e) => { e.preventDefault(); onClose(); }}
      onClick={(e) => { if (e.target === ref.current) onClose(); }} aria-labelledby="modal-title">
      <div className="modal-body">
        <h2 id="modal-title">{title}</h2>
        {children}
      </div>
    </dialog>
  );
}

export function useCountdown(seconds: number) {
  const [left, setLeft] = useState(seconds);
  useEffect(() => {
    setLeft(seconds);
    if (seconds <= 0) return;
    const end = Date.now() + seconds * 1000;
    const t = setInterval(() => {
      const l = Math.max(0, Math.ceil((end - Date.now()) / 1000));
      setLeft(l);
      if (l === 0) clearInterval(t);
    }, 500);
    return () => clearInterval(t);
  }, [seconds]);
  return left;
}
