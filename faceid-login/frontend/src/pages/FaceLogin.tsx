import { useState } from "react";
import { api, ApiError, type ChallengeInfo, type FrameState } from "../lib/api";
import { navigate } from "../lib/router";
import { FaceScanner } from "../components/FaceScanner";
import { ArrowIcon } from "../components/Icons";
import { Notice } from "../components/ui";

export function FaceLogin({ onAuthenticated }: { onAuthenticated: () => void }) {
  const [run, setRun] = useState(0);
  const [result, setResult] = useState<{ kind: "error" | "warning"; message: string; code?: string } | null>(null);

  const start = () => api.post<ChallengeInfo>("/api/face/login/start");

  function finish(st: FrameState) {
    if (st.status === "success") {
      onAuthenticated();
      return;
    }
    if (st.locked) {
      setResult({ kind: "warning", message: `Demasiados intentos fallidos. Espera ${st.locked} s o utiliza tu contraseña.` });
    } else {
      setResult({ kind: "error", message: st.message });
    }
  }

  function startError(e: ApiError) {
    setResult({ kind: e.code === "face_not_enrolled" ? "warning" : "error", message: e.message, code: e.code });
  }

  return (
    <section className="card scan-card" aria-labelledby="face-title">
      <div className="card-head">
        <button className="icon-btn" type="button" onClick={() => navigate("login")} aria-label="Volver">
          <ArrowIcon />
        </button>
        <h1 id="face-title">Acceder con Face ID</h1>
      </div>

      {result ? (
        <div className="result">
          <Notice kind={result.kind}>{result.message}</Notice>
          <div className="stack">
            {result.code === "face_not_enrolled" ? (
              <button className="btn btn-primary" type="button" onClick={() => navigate("enroll")}>Configurar Face ID</button>
            ) : result.code !== "locked" && (
              <button className="btn btn-primary" type="button" onClick={() => { setResult(null); setRun((r) => r + 1); }}>
                Intentar de nuevo
              </button>
            )}
            <button className="btn btn-secondary" type="button" onClick={() => navigate("login")}>Usar contraseña</button>
          </div>
        </div>
      ) : (
        <FaceScanner key={run} start={start} onFinish={finish} onStartError={startError} />
      )}
    </section>
  );
}
