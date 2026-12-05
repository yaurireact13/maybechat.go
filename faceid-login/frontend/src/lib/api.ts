// Cliente HTTP. Todas las peticiones de escritura llevan la cabecera anti-CSRF.
export class ApiError extends Error {
  status: number;
  code: string;
  retryAfter?: number;
  constructor(status: number, code: string, message: string, retryAfter?: number) {
    super(message);
    this.status = status;
    this.code = code;
    this.retryAfter = retryAfter;
  }
}

async function request<T>(method: string, url: string, body?: unknown, raw?: Blob): Promise<T> {
  const headers: Record<string, string> = { "X-FaceID-Request": "1" };
  let payload: BodyInit | undefined;
  if (raw) {
    headers["Content-Type"] = "image/jpeg";
    payload = raw;
  } else if (body !== undefined) {
    headers["Content-Type"] = "application/json";
    payload = JSON.stringify(body);
  }
  let res: Response;
  try {
    res = await fetch(url, { method, headers, body: payload, credentials: "same-origin", cache: "no-store" });
  } catch {
    throw new ApiError(0, "network", "No se pudo conectar con el servidor. Comprueba que el backend esté en ejecución.");
  }
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    const d = (data && data.detail) || {};
    throw new ApiError(
      res.status,
      d.error || "error",
      d.message || "Ocurrió un error inesperado.",
      d.retry_after ?? (Number(res.headers.get("Retry-After")) || undefined),
    );
  }
  return data as T;
}

export const api = {
  get: <T>(url: string) => request<T>("GET", url),
  post: <T>(url: string, body?: unknown) => request<T>("POST", url, body ?? {}),
  frame: <T>(url: string, blob: Blob) => request<T>("POST", url, undefined, blob),
};

export interface Status {
  setup_required: boolean;
  can_setup: boolean;
  face_enrolled: boolean;
  authenticated: boolean;
  lock_remaining: number;
}

export interface Step {
  key: string;
  label?: string;
  done: boolean;
}

export interface ChallengeInfo {
  challenge_id: string;
  kind: "login" | "enroll" | "remote";
  timeout: number;
  steps: Step[];
  requester?: { device: string; ip: string };
}

export interface FrameState {
  status: "active" | "success" | "failed";
  reason: string | null;
  steps: Step[];
  step: number;
  current: string | null;
  instruction: string;
  issue: string | null;
  message: string;
  progress: number;
  hold: number;
  hold_required: number;
  face: { x: number; y: number; w: number; h: number } | null;
  faces: number;
  remaining: number;
  locked?: number;
  throttled?: boolean;
}

export interface Me {
  name: string;
  session: { created_at: number; method: string };
  last_access: { ts: number; event: string; ip: string } | null;
  face: { enrolled: boolean; created_at: number | null; templates: number };
  password_changed_at: number;
  events: { ts: number; event: string; label: string; ip: string; user_agent: string }[];
}
