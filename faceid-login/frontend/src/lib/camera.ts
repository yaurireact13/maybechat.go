// Gestión de cámaras: enumeración, selección automática (prioriza la Micronics
// Magnus MIC W701 en PC y la cámara frontal en celulares), conexión en caliente
// y mensajes de error comprensibles.
import { useCallback, useEffect, useRef, useState } from "react";
import { isMobile } from "./format";

const PREF_KEY = "faceid.camera";
const PREFERRED = /micronics|magnus|w701/i;

export interface CameraDevice {
  deviceId: string;
  label: string;
}

function describeError(err: unknown): string {
  if (!window.isSecureContext) {
    return "El navegador solo permite la cámara en HTTPS. Abre la dirección https:// que muestra el servidor.";
  }
  const name = (err as DOMException)?.name;
  switch (name) {
    case "NotAllowedError":
    case "SecurityError":
      return "Permiso de cámara denegado. Actívalo en la configuración del sitio (icono del candado) y recarga la página.";
    case "NotFoundError":
    case "OverconstrainedError":
      return "No se encontró ninguna cámara. Conecta la cámara USB o comprueba que no esté deshabilitada.";
    case "NotReadableError":
    case "AbortError":
      return "La cámara está en uso por otra aplicación (Zoom, Teams, Cámara de Windows…). Ciérrala e inténtalo de nuevo.";
    default:
      return "No se pudo iniciar la cámara. Desconéctala y vuelve a conectarla, o elige otra.";
  }
}

export function useCamera(active: boolean) {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const genRef = useRef(0); // evita fugas si se desmonta mientras se abre la cámara
  const [devices, setDevices] = useState<CameraDevice[]>([]);
  const [selected, setSelected] = useState<string | null>(() => localStorage.getItem(PREF_KEY));
  const [activeId, setActiveId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [ready, setReady] = useState(false);
  const [label, setLabel] = useState("");

  const refreshDevices = useCallback(async () => {
    if (!navigator.mediaDevices?.enumerateDevices) return [];
    const list = (await navigator.mediaDevices.enumerateDevices())
      .filter((d) => d.kind === "videoinput")
      .map((d, i) => ({ deviceId: d.deviceId, label: d.label || `Cámara ${i + 1}` }));
    setDevices(list);
    return list;
  }, []);

  const stop = useCallback(() => {
    genRef.current += 1;
    streamRef.current?.getTracks().forEach((t) => t.stop());
    streamRef.current = null;
    setReady(false);
  }, []);

  const start = useCallback(async (wanted: string | null) => {
    stop();
    const gen = genRef.current;
    setError(null);
    if (!navigator.mediaDevices?.getUserMedia) {
      setError(describeError(new DOMException("", "SecurityError")));
      return;
    }
    const base: MediaTrackConstraints = { width: { ideal: 1280 }, height: { ideal: 720 }, frameRate: { ideal: 30 } };
    const attempt = async (c: MediaTrackConstraints) => navigator.mediaDevices.getUserMedia({ video: c, audio: false });
    try {
      let stream: MediaStream;
      try {
        stream = await attempt(wanted ? { ...base, deviceId: { exact: wanted } } : { ...base, facingMode: "user" });
      } catch (e) {
        if ((e as DOMException).name === "NotAllowedError") throw e;
        stream = await attempt({ facingMode: "user" }); // la cámara guardada ya no existe: usar cualquiera
      }
      if (gen !== genRef.current) {
        stream.getTracks().forEach((t) => t.stop());
        return;
      }
      streamRef.current = stream;
      const track = stream.getVideoTracks()[0];
      const list = await refreshDevices(); // las etiquetas solo están disponibles tras dar permiso
      const current = track.getSettings().deviceId ?? null;

      // Primera vez en PC: si existe la Micronics Magnus y no es la activa, cambiar a ella.
      const preferred = list.find((d) => PREFERRED.test(d.label));
      if (!wanted && !isMobile() && preferred && preferred.deviceId !== current) {
        localStorage.setItem(PREF_KEY, preferred.deviceId);
        setSelected(preferred.deviceId);
        return; // el efecto reiniciará con la cámara preferida
      }
      setLabel(track.label);
      if (current) {
        setActiveId(current);
        localStorage.setItem(PREF_KEY, current);
      }
      const video = videoRef.current;
      if (video) {
        video.srcObject = stream;
        await video.play().catch(() => undefined);
      }
      if (gen !== genRef.current) return;
      track.addEventListener("ended", () => {
        setReady(false);
        setError("Se desconectó la cámara. Vuelve a conectarla o elige otra.");
      });
      setReady(true);
    } catch (e) {
      if (gen === genRef.current) setError(describeError(e));
    }
  }, [refreshDevices, stop]);

  useEffect(() => {
    if (!active) {
      stop();
      return;
    }
    start(selected);
    return stop;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [active, selected]);

  useEffect(() => {
    const md = navigator.mediaDevices;
    if (!md) return;
    const on = () => refreshDevices();
    md.addEventListener("devicechange", on);
    return () => md.removeEventListener("devicechange", on);
  }, [refreshDevices]);

  const select = useCallback((id: string) => {
    localStorage.setItem(PREF_KEY, id);
    setSelected(id);
  }, []);

  return { videoRef, devices, deviceId: activeId ?? selected, select, error, ready, label, retry: () => start(selected) };
}

// Captura un fotograma SIN espejo, reducido a 640 px como máximo, en JPEG.
export function captureFrame(video: HTMLVideoElement, canvas: HTMLCanvasElement): Promise<Blob | null> {
  const vw = video.videoWidth, vh = video.videoHeight;
  if (!vw || !vh) return Promise.resolve(null);
  const scale = Math.min(1, 640 / Math.max(vw, vh));
  canvas.width = Math.round(vw * scale);
  canvas.height = Math.round(vh * scale);
  const ctx = canvas.getContext("2d");
  if (!ctx) return Promise.resolve(null);
  ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
  return new Promise((resolve) => canvas.toBlob((b) => resolve(b), "image/jpeg", 0.85));
}
