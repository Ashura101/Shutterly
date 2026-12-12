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
