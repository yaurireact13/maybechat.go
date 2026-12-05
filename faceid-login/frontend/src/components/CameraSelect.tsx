import { CameraIcon } from "./Icons";
import type { CameraDevice } from "../lib/camera";

export function CameraSelect({ devices, value, onChange }: {
  devices: CameraDevice[]; value: string | null; onChange: (id: string) => void;
}) {
  if (devices.length === 0) return null;
  return (
    <div className="camera-select">
      <CameraIcon />
      <label className="sr-only" htmlFor="camera">Cámara</label>
      <select id="camera" value={value ?? ""} onChange={(e) => onChange(e.target.value)} disabled={devices.length < 2}>
        {devices.map((d) => (
          <option key={d.deviceId} value={d.deviceId}>{d.label}</option>
        ))}
      </select>
    </div>
  );
}
