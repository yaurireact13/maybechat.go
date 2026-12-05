import { useCallback, useEffect, useState } from "react";
import { api, type Status } from "./lib/api";
import { navigate, useRoute } from "./lib/router";
import { Shell, Spinner, Notice } from "./components/ui";
import { Login } from "./pages/Login";
import { FaceLogin } from "./pages/FaceLogin";
import { Enroll } from "./pages/Enroll";
import { Dashboard } from "./pages/Dashboard";
import { Setup } from "./pages/Setup";
import { Station } from "./pages/Station";
import { Remote } from "./pages/Remote";

export default function App() {
  const route = useRoute();
  const [status, setStatus] = useState<Status | null>(null);
  const [error, setError] = useState<string | null>(null);

  const refresh = useCallback(async () => {
    try {
      setStatus(await api.get<Status>("/api/status"));
      setError(null);
    } catch (e) {
      setError((e as Error).message);
    }
  }, []);

  useEffect(() => { refresh(); }, [refresh, route]);

  // Protección de rutas en el cliente (el servidor valida siempre la sesión).
  useEffect(() => {
    if (!status) return;
    if (status.setup_required && route !== "setup") navigate("setup");
    else if (!status.setup_required && route === "setup") navigate(status.authenticated ? "dashboard" : "login");
    else if (status.authenticated && (route === "login" || route === "face" || route === "remote")) navigate("dashboard");
    else if (!status.authenticated && route === "dashboard") navigate("login");
  }, [status, route]);

  // Se espera el estado actualizado antes de navegar para que el guardián de rutas no use datos viejos.
  const authed = useCallback(async () => { await refresh(); navigate("dashboard"); }, [refresh]);
  const loggedOut = useCallback(async () => { await refresh(); navigate("login"); }, [refresh]);

  if (error && !status) {
    return <Shell><div className="center-page"><Notice kind="error">{error}</Notice>
      <button className="btn btn-secondary" type="button" onClick={refresh}>Reintentar</button></div></Shell>;
  }
  if (!status) return <Shell><div className="center-page"><Spinner /></div></Shell>;

  return (
    <Shell wide={route === "dashboard"}>
      {route === "setup" && <Setup status={status} onDone={authed} />}
      {route === "login" && <Login status={status} onAuthenticated={authed} />}
      {route === "face" && <FaceLogin onAuthenticated={authed} />}
      {route === "enroll" && <Enroll authenticated={status.authenticated} />}
      {route === "dashboard" && status.authenticated && <Dashboard onLogout={loggedOut} />}
      {route === "station" && <Station />}
      {route === "remote" && <Remote onAuthenticated={authed} />}
    </Shell>
  );
}
