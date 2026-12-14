import type {
  OverlayDisplayMode,
  OverlayTransform,
  OverlayTransformPatch,
} from './types';

export const OVERLAY_OPACITY_MIN = 0.1;
export const OVERLAY_OPACITY_MAX = 1;
export const OVERLAY_SCALE_MIN = 0.4;
export const OVERLAY_SCALE_MAX = 3;
export const OVERLAY_ROTATION_MIN = -180;
export const OVERLAY_ROTATION_MAX = 180;
export const OVERLAY_OFFSET_LIMIT_PX = 240;

export const DEFAULT_OVERLAY_TRANSFORM: OverlayTransform = {
  opacity: 0.55,
  scale: 1,
  rotationDegrees: 0,
  offsetX: 0,
  offsetY: 0,
};

function clamp(value: number, min: number, max: number, fallback: number): number {
  if (!Number.isFinite(value)) {
    return fallback;
  }
  return Math.min(max, Math.max(min, value));
}

export function clampOverlayOpacity(opacity: number): number {
  return clamp(opacity, OVERLAY_OPACITY_MIN, OVERLAY_OPACITY_MAX, 0.55);
}

export function clampOverlayScale(scale: number): number {
  return clamp(scale, OVERLAY_SCALE_MIN, OVERLAY_SCALE_MAX, 1);
}

export function clampOverlayRotation(rotationDegrees: number): number {
  return clamp(
    rotationDegrees,
    OVERLAY_ROTATION_MIN,
    OVERLAY_ROTATION_MAX,
    0,
  );
}

export function clampOverlayOffset(offset: number): number {
  return clamp(offset, -OVERLAY_OFFSET_LIMIT_PX, OVERLAY_OFFSET_LIMIT_PX, 0);
}

export function normalizeOverlayTransform(
  transform?: Partial<OverlayTransform>,
): OverlayTransform {
  const base = transform ?? {};
  return {
    opacity: clampOverlayOpacity(
      base.opacity ?? DEFAULT_OVERLAY_TRANSFORM.opacity,
    ),
    scale: clampOverlayScale(base.scale ?? DEFAULT_OVERLAY_TRANSFORM.scale),
    rotationDegrees: clampOverlayRotation(
      base.rotationDegrees ?? DEFAULT_OVERLAY_TRANSFORM.rotationDegrees,
    ),
    offsetX: clampOverlayOffset(
      base.offsetX ?? DEFAULT_OVERLAY_TRANSFORM.offsetX,
    ),
    offsetY: clampOverlayOffset(
      base.offsetY ?? DEFAULT_OVERLAY_TRANSFORM.offsetY,
    ),
  };
}

export function updateOverlayTransform(
  current: OverlayTransform,
  patch: OverlayTransformPatch,
): OverlayTransform {
  return normalizeOverlayTransform({
    ...current,
    ...(patch.opacity !== undefined ? { opacity: patch.opacity } : {}),
    ...(patch.scale !== undefined ? { scale: patch.scale } : {}),
    ...(patch.rotationDegrees !== undefined
      ? { rotationDegrees: patch.rotationDegrees }
      : {}),
    ...(patch.offsetX !== undefined ? { offsetX: patch.offsetX } : {}),
    ...(patch.offsetY !== undefined ? { offsetY: patch.offsetY } : {}),
  });
}

export function resetOverlayTransform(): OverlayTransform {
  return { ...DEFAULT_OVERLAY_TRANSFORM };
}

export function computeTouchDistance(
  x1: number,
  y1: number,
  x2: number,
  y2: number,
): number {
  if (
    !Number.isFinite(x1) ||
    !Number.isFinite(y1) ||
    !Number.isFinite(x2) ||
    !Number.isFinite(y2)
  ) {
    return 0;
  }
  return Math.hypot(x2 - x1, y2 - y1);
}

export function computeTouchAngleDegrees(
  x1: number,
  y1: number,
  x2: number,
  y2: number,
): number {
  if (
    !Number.isFinite(x1) ||
    !Number.isFinite(y1) ||
    !Number.isFinite(x2) ||
    !Number.isFinite(y2)
  ) {
    return 0;
  }
  return (Math.atan2(y2 - y1, x2 - x1) * 180) / Math.PI;
}

/**
 * Scales and rotates the reference overlay from a two-finger pinch gesture. Distances and angles
 * come from the two active touch points in page coordinates.
 */
export function applyOverlayPinch(
  base: OverlayTransform,
  startDistance: number,
  currentDistance: number,
  startAngleDegrees: number,
  currentAngleDegrees: number,
): OverlayTransform {
  const safeStart = startDistance > 1 ? startDistance : 1;
  const ratio = currentDistance > 0 ? currentDistance / safeStart : 1;
  const angleDelta = Number.isFinite(startAngleDegrees) &&
    Number.isFinite(currentAngleDegrees)
    ? currentAngleDegrees - startAngleDegrees
    : 0;
  return updateOverlayTransform(base, {
    scale: base.scale * ratio,
    rotationDegrees: base.rotationDegrees + angleDelta,
  });
}

/** Translates the reference overlay from a single-finger drag gesture in pixels. */
export function applyOverlayDrag(
  base: OverlayTransform,
  dx: number,
  dy: number,
): OverlayTransform {
  return updateOverlayTransform(base, {
    offsetX: base.offsetX + (Number.isFinite(dx) ? dx : 0),
    offsetY: base.offsetY + (Number.isFinite(dy) ? dy : 0),
  });
}

export function rotateOverlayByQuarterTurn(
  base: OverlayTransform,
  direction: 1 | -1 = 1,
): OverlayTransform {
  const next = base.rotationDegrees + 90 * direction;
  const wrapped = ((((next + 180) % 360) + 360) % 360) - 180;
  return updateOverlayTransform(base, {
    rotationDegrees: wrapped === -180 ? 180 : wrapped,
  });
}

export function oppositeOverlayMode(mode: OverlayDisplayMode): OverlayDisplayMode {
  return mode === 'FULL' ? 'CUTOUT' : 'FULL';
}

export function formatOverlayPercent(value: number): string {
  return `${Math.round(clampOverlayOpacity(value) * 100)}%`;
}

export function formatOverlayScale(value: number): string {
  return `${clampOverlayScale(value).toFixed(2)}×`;
}

export function formatOverlayDegrees(value: number): string {
  return `${Math.round(clampOverlayRotation(value))}°`;
}

export function formatOverlayOffset(value: number): string {
  const clamped = clampOverlayOffset(value);
  const rounded = Math.round(clamped);
  return `${rounded > 0 ? '+' : ''}${rounded}px`;
}

export function formatCompareSplitPercent(ratio: number): string {
  const clamped = clamp(ratio, 0.05, 0.95, 0.5);
  return `${Math.round(clamped * 100)}%`;
}
