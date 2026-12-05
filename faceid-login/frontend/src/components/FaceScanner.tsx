// Escáner facial: vista previa en vivo, anillo de progreso por pasos, guía de
// posicionamiento y envío de fotogramas al backend (que decide todo).
import { useCallback, useEffect, useRef, useState } from "react";
import { api, ApiError, type ChallengeInfo, type FrameState, type Step } from "../lib/api";
import { captureFrame, useCamera } from "../lib/camera";
import { CameraSelect } from "./CameraSelect";
import { ArrowIcon, CheckIcon } from "./Icons";
import { Notice, Spinner } from "./ui";

const LABELS: Record<string, string> = {
  center: "Mira directamente a la cámara",
  left: "Gira lentamente hacia la izquierda",
  right: "Gira lentamente hacia la derecha",
  up: "Mira ligeramente hacia arriba",
  center_end: "Regresa a la posición frontal",
};
const SHORT: Record<string, string> = {
  center: "Frente", left: "Izquierda", right: "Derecha", up: "Arriba", center_end: "Frente",
};

type Phase = "starting" | "scanning" | "success" | "failed";

function arc(r: number, a0: number, a1: number) {
  const p = (a: number) => [160 + r * Math.cos((a - 90) * Math.PI / 180), 160 + r * Math.sin((a - 90) * Math.PI / 180)];
  const [x0, y0] = p(a0), [x1, y1] = p(a1);
  return `M ${x0} ${y0} A ${r} ${r} 0 ${a1 - a0 > 180 ? 1 : 0} 1 ${x1} ${y1}`;
}

function Ring({ steps, index, fill, phase }: { steps: Step[]; index: number; fill: number; phase: Phase }) {
  const n = Math.max(steps.length, 1);
  const gap = n > 1 ? 7 : 0;
  const seg = 360 / n;
  return (
    <svg className={`ring ring-${phase}`} viewBox="0 0 320 320" aria-hidden="true">
      <circle className="ring-track" cx="160" cy="160" r="152" />
      {steps.map((s, i) => {
        const a0 = i * seg + gap / 2, a1 = (i + 1) * seg - gap / 2;
        const done = phase === "success" || i < index;
        const f = done ? 1 : i === index ? fill : 0;
        return (
          <g key={`${s.key}-${i}`}>
            <path className="ring-seg" d={arc(152, a0, a1)} />
            {f > 0.01 && <path className={done ? "ring-fill done" : "ring-fill"} d={arc(152, a0, a0 + (a1 - a0) * Math.min(1, f))} />}
          </g>
        );
      })}
    </svg>
  );
}

export function FaceScanner({ start, onFinish, onStartError, showSteps = false }: {
  start: () => Promise<ChallengeInfo>;
  onFinish: (state: FrameState) => void;
  onStartError?: (e: ApiError) => void;
  showSteps?: boolean;
}) {
  const [running, setRunning] = useState(true);
  const cam = useCamera(running);
  const canvasRef = useRef<HTMLCanvasElement>(document.createElement("canvas"));
  const [phase, setPhase] = useState<Phase>("starting");
  const [info, setInfo] = useState<ChallengeInfo | null>(null);
  const [state, setState] = useState<FrameState | null>(null);
  const [error, setError] = useState<string | null>(null);
  const finishRef = useRef(onFinish);
  finishRef.current = onFinish;

  // 1. Crear el reto en el servidor cuando la cámara está lista (una sola vez;
  //    si se cambia de cámara, el mismo reto continúa con la nueva).
  useEffect(() => {
    if (!cam.ready || info) return;
    let cancelled = false;
    start()
      .then((ch) => { if (!cancelled) { setInfo(ch); setPhase("scanning"); } })
      .catch((e: ApiError) => {
        if (cancelled) return;
        setRunning(false);
        setPhase("failed");
        if (onStartError) onStartError(e);
        else setError(e.message);
      });
    return () => { cancelled = true; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [cam.ready, info]);

  // 2. Bucle de envío de fotogramas (autorregulado: espera cada respuesta).
  useEffect(() => {
    if (phase !== "scanning" || !info || !cam.ready) return;
    let stop = false;
    const url = `/api/face/challenge/${info.challenge_id}/frame`;
    (async () => {
      while (!stop) {
        const t0 = performance.now();
        const video = cam.videoRef.current;
        const blob = video ? await captureFrame(video, canvasRef.current) : null;
        if (blob && !stop) {
          try {
            const st = await api.frame<FrameState>(url, blob);
            if (stop) break;
            setState(st);
            if (st.status !== "active") {
              setPhase(st.status === "success" ? "success" : "failed");
              setRunning(false);
              setTimeout(() => finishRef.current(st), st.status === "success" ? 900 : 0);
              return;
            }
          } catch (e) {
            if (stop) break;
            setError((e as ApiError).message);
            setPhase("failed");
            setRunning(false);
            return;
          }
        }
        const wait = Math.max(0, 110 - (performance.now() - t0));
        await new Promise((r) => setTimeout(r, wait));
      }
    })();
    return () => {
      stop = true;
    };
  }, [phase, info, cam.ready, cam.videoRef]);

  // Cancelar el reto en el servidor al salir sin terminar.
  const infoRef = useRef<ChallengeInfo | null>(null);
  infoRef.current = info;
  const phaseRef = useRef(phase);
  phaseRef.current = phase;
  useEffect(() => () => {
    if (infoRef.current && phaseRef.current === "scanning") {
      api.post(`/api/face/challenge/${infoRef.current.challenge_id}/cancel`).catch(() => undefined);
    }
  }, []);

  const changeCamera = useCallback((id: string) => cam.select(id), [cam]);

  const steps = state?.steps ?? info?.steps.map((s) => ({ ...s, label: LABELS[s.key] })) ?? [];
  const index = state?.step ?? 0;
  const current = state?.current ?? steps[0]?.key ?? "center";
  const holdFill = state && state.hold_required ? state.hold / state.hold_required : 0;
  const fill = Math.max(holdFill, (state?.progress ?? 0) * 0.55);
  const face = state?.face;
  const searching = phase === "scanning" && (!state || state.faces === 0);
  const instruction = phase === "success" ? (state?.message || "Listo")
    : phase === "starting" ? "Preparando la cámara…"
    : state?.instruction || LABELS[current] || "";
  const issue = phase === "scanning" && state?.issue ? state.message : null;

  // Recuadro del rostro sobre la vista (espejada, object-fit: cover).
  let boxStyle: React.CSSProperties | undefined;
  const video = cam.videoRef.current;
  if (face && video && video.videoWidth) {
    const vw = video.videoWidth, vh = video.videoHeight, S = video.clientWidth || 1;
    const scale = Math.max(S / vw, S / vh);
    const dw = vw * scale, dh = vh * scale, ox = (S - dw) / 2, oy = (S - dh) / 2;
    const x = 1 - face.x - face.w;
    boxStyle = {
      left: `${((ox + x * dw) / S) * 100}%`, top: `${((oy + face.y * dh) / S) * 100}%`,
      width: `${((face.w * dw) / S) * 100}%`, height: `${((face.h * dh) / S) * 100}%`,
    };
  }

  return (
    <div className="scanner-wrap">
      {cam.error && (
        <>
          <Notice kind="error">{cam.error}</Notice>
          <button className="btn btn-secondary" onClick={cam.retry} type="button">Reintentar</button>
        </>
      )}
      <div className={`scanner ${phase} ${searching ? "searching" : ""}`} hidden={!!cam.error}>
        <Ring steps={steps} index={index} fill={fill} phase={phase} />
        <div className="scanner-view">
          <video ref={cam.videoRef} playsInline muted autoPlay className="scanner-video" />
          {face && phase === "scanning" && <div className={`face-box ${state?.issue ? "warn" : ""}`} style={boxStyle} />}
          {phase === "success" && <div className="scanner-check"><CheckIcon width={64} height={64} /></div>}
          {phase !== "success" && phase !== "failed" && (phase === "starting" || !cam.ready) && <div className="scanner-loading"><Spinner label="Iniciando cámara" /></div>}
        </div>
        {phase === "scanning" && (current === "left" || current === "right" || current === "up") && (
          <div className={`direction direction-${current}`} aria-hidden="true"><ArrowIcon width={28} height={28} /></div>
        )}
      </div>

      <div className="scanner-text" aria-live="polite" hidden={!!cam.error}>
        <p className="scanner-instruction">{instruction}</p>
        {issue && <p className="scanner-issue">{issue}</p>}
        {!issue && phase === "scanning" && state && (
          <p className="scanner-sub">{state.remaining > 0 ? `${state.remaining} s restantes` : ""}</p>
        )}
      </div>

      {error && <Notice kind="error">{error}</Notice>}

      {showSteps && steps.length > 0 && (
        <ol className="steps">
          {steps.map((s, i) => (
            <li key={`${s.key}-${i}`} className={i < index || phase === "success" ? "done" : i === index ? "current" : ""}>
              <span className="step-dot">{i < index || phase === "success" ? <CheckIcon width={12} height={12} /> : i + 1}</span>
              {SHORT[s.key]}
            </li>
          ))}
        </ol>
      )}

      <div className="scanner-footer">
        <CameraSelect devices={cam.devices} value={cam.deviceId} onChange={changeCamera} />
        {cam.devices.length === 0 && cam.label && <span className="cam-label" title={cam.label}>{cam.label}</span>}
      </div>
    </div>
  );
}
