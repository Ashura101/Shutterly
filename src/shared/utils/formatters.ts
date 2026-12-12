/** Formats elapsed milliseconds as `MM:SS` for recording timers. */
export function formatDurationMs(durationMs: number): string {
  const safeMs = Number.isFinite(durationMs) ? Math.max(0, durationMs) : 0;
  const totalSeconds = Math.floor(safeMs / 1000);
  const minutes = Math.floor(totalSeconds / 60);
  const seconds = totalSeconds % 60;
  return `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`;
}

/** Formats byte counts into compact KB / MB labels. */
export function formatFileSize(bytes: number): string {
  const safeBytes = Number.isFinite(bytes) ? Math.max(0, bytes) : 0;
  if (safeBytes < 1024) {
    return `${Math.round(safeBytes)} B`;
  }
  if (safeBytes < 1024 * 1024) {
    return `${(safeBytes / 1024).toFixed(1)} KB`;
  }
  return `${(safeBytes / (1024 * 1024)).toFixed(2)} MB`;
}

/** Formats EV compensation offset with explicit sign (`+0.7 EV`, `-1.0 EV`, `0.0 EV`). */
export function formatExposureEv(ev: number): string {
  const safeEv = Number.isFinite(ev) ? ev : 0;
  const normalized = Math.abs(safeEv) < 0.05 ? 0 : safeEv;
  const sign = normalized > 0 ? '+' : '';
  return `${sign}${normalized.toFixed(1)} EV`;
}

/** Ensures file system paths carry a `file://` URI scheme while leaving content/http URIs intact. */
export function toFileUri(pathOrUri: string): string {
  if (/^(file|content|https?|data):/i.test(pathOrUri)) {
    return pathOrUri;
  }
  return `file://${pathOrUri}`;
}

/** Formats shutter speed in nanoseconds into classic camera notation (`1/2000s`, `1/60s`, `0.5s`). */
export function formatShutterSpeedNs(shutterNs: number | undefined): string {
  if (shutterNs == null || !Number.isFinite(shutterNs) || shutterNs <= 0) {
    return 'AUTO';
  }
  return formatShutterSpeedSec(shutterNs / 1_000_000_000);
}

/** Formats shutter speed in seconds into classic camera notation (`1/250s`, `0.3s`, `1.5s`). */
export function formatShutterSpeedSec(sec: number | undefined): string {
  if (sec == null || !Number.isFinite(sec) || sec <= 0) {
    return 'n/a';
  }
  if (sec >= 0.25) {
    const rounded = sec >= 10 ? sec.toFixed(0) : sec.toFixed(2).replace(/\.?0+$/, '');
    return `${rounded}s`;
  }
  const denom = Math.max(1, Math.round(1 / sec));
  return `1/${denom}s`;
}

/** Formats lens focus distance in diopters (`∞` near 0, else `2.5 D`). */
export function formatFocusDiopters(diopters: number | undefined): string {
  if (diopters == null || !Number.isFinite(diopters)) {
    return 'AUTO';
  }
  if (diopters <= 0.05) {
    return '∞';
  }
  return `${diopters.toFixed(1)} D`;
}

/** Formats correlated color temperature in Kelvin (`5500K`). */
export function formatKelvin(kelvin: number | undefined): string {
  if (kelvin == null || !Number.isFinite(kelvin) || kelvin <= 0) {
    return 'AUTO';
  }
  return `${Math.round(kelvin)}K`;
}

/** Formats video bitrate in bps into Mbps (`45 Mbps`). */
export function formatBitrateBps(bps: number | undefined): string {
  if (bps == null || !Number.isFinite(bps) || bps <= 0) {
    return '0 Mbps';
  }
  const mbps = bps / 1_000_000;
  return mbps >= 10 ? `${Math.round(mbps)} Mbps` : `${mbps.toFixed(1)} Mbps`;
}
