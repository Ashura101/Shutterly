import {
  clampZoomRatio,
  type CameraAspectRatio,
  type CameraFlashMode,
  type CameraFloatRange,
  type CameraTimerSeconds,
} from '../../native';
import type { CameraCaptureMode, ViewfinderFrame } from './types';

/**
 * Computes the centered viewfinder rectangle inside a container, matching native
 * `PreviewLayoutMapper.computePreviewFrameSize` so the 3x3 grid and tap-to-focus coordinate
 * mapping align accurately with the active `PreviewView`.
 */
export function computeViewfinderFrame(
  containerWidth: number,
  containerHeight: number,
  aspectRatio: CameraAspectRatio,
): ViewfinderFrame {
  if (containerWidth <= 0 || containerHeight <= 0) {
    return { left: 0, top: 0, width: 0, height: 0 };
  }
  if (aspectRatio === 'full') {
    return {
      left: 0,
      top: 0,
      width: containerWidth,
      height: containerHeight,
    };
  }

  const isPortrait = containerHeight >= containerWidth;
  let targetRatio: number;
  switch (aspectRatio) {
    case '4:3':
      targetRatio = isPortrait ? 3 / 4 : 4 / 3;
      break;
    case '16:9':
      targetRatio = isPortrait ? 9 / 16 : 16 / 9;
      break;
    case '1:1':
      targetRatio = 1;
      break;
    default:
      return {
        left: 0,
        top: 0,
        width: containerWidth,
        height: containerHeight,
      };
  }

  const containerRatio = containerWidth / containerHeight;
  let width: number;
  let height: number;
  if (containerRatio > targetRatio) {
    height = containerHeight;
    width = Math.min(containerWidth, Math.max(1, Math.round(containerHeight * targetRatio)));
  } else {
    width = containerWidth;
    height = Math.min(containerHeight, Math.max(1, Math.round(containerWidth / targetRatio)));
  }

  return {
    left: Math.round((containerWidth - width) / 2),
    top: Math.round((containerHeight - height) / 2),
    width,
    height,
  };
}

/**
 * Converts tap coordinates relative to the preview container into normalized `[0..1]` coordinates
 * inside the active viewfinder frame. Returns `null` if the tap landed outside the active frame.
 */
export function mapTapToNormalizedPoint(
  tapX: number,
  tapY: number,
  frame: ViewfinderFrame,
): { x: number; y: number } | null {
  if (
    frame.width <= 0 ||
    frame.height <= 0 ||
    !Number.isFinite(tapX) ||
    !Number.isFinite(tapY)
  ) {
    return null;
  }

  if (
    tapX < frame.left ||
    tapX > frame.left + frame.width ||
    tapY < frame.top ||
    tapY > frame.top + frame.height
  ) {
    return null;
  }

  const normalizedX = (tapX - frame.left) / frame.width;
  const normalizedY = (tapY - frame.top) / frame.height;
  return {
    x: Math.min(1, Math.max(0, normalizedX)),
    y: Math.min(1, Math.max(0, normalizedY)),
  };
}

/** Euclidean distance between two touch points in screen coordinates. */
export function computeTouchDistance(
  x1: number,
  y1: number,
  x2: number,
  y2: number,
): number {
  const dx = x2 - x1;
  const dy = y2 - y1;
  return Math.hypot(dx, dy);
}

/** Computes clamped target zoom ratio from an initial pinch span and current pinch span. */
export function computePinchZoomRatio(
  initialZoom: number,
  initialDistance: number,
  currentDistance: number,
  range: CameraFloatRange,
): number {
  if (
    !Number.isFinite(initialZoom) ||
    !Number.isFinite(initialDistance) ||
    !Number.isFinite(currentDistance) ||
    initialDistance <= 1
  ) {
    return clampZoomRatio(initialZoom, range);
  }
  const scale = currentDistance / initialDistance;
  return clampZoomRatio(initialZoom * scale, range);
}

/** Cycles photo/preview aspect ratios across `4:3`, `16:9`, and `1:1`. */
export function cycleAspectRatio(
  current: CameraAspectRatio,
): CameraAspectRatio {
  switch (current) {
    case '4:3':
      return '16:9';
    case '16:9':
      return '1:1';
    case '1:1':
    case 'full':
    default:
      return '4:3';
  }
}

/** Cycles shutter timer duration across `0` (Off), `3`s, and `10`s. */
export function cycleTimerSeconds(
  current: CameraTimerSeconds,
): CameraTimerSeconds {
  switch (current) {
    case 0:
      return 3;
    case 3:
      return 10;
    case 10:
    default:
      return 0;
  }
}

/** Cycles flash/torch modes based on active capture mode and hardware flash capability. */
export function cycleFlashMode(
  current: CameraFlashMode,
  captureMode: CameraCaptureMode,
  hasFlashUnit: boolean,
): CameraFlashMode {
  if (!hasFlashUnit) {
    return 'OFF';
  }
  if (captureMode === 'VIDEO') {
    return current === 'TORCH' ? 'OFF' : 'TORCH';
  }
  switch (current) {
    case 'OFF':
      return 'AUTO';
    case 'AUTO':
      return 'ON';
    case 'ON':
      return 'TORCH';
    case 'TORCH':
    default:
      return 'OFF';
  }
}

/** Formats zoom ratio labels consistently (`0.6×`, `1×`, `3×`, `2.4×`). */
export function formatZoomChipLabel(zoomRatio: number): string {
  if (!Number.isFinite(zoomRatio) || zoomRatio <= 0) {
    return '1×';
  }
  const rounded = Math.round(zoomRatio * 10) / 10;
  if (Math.abs(rounded - Math.round(rounded)) < 0.05) {
    return `${Math.round(rounded)}×`;
  }
  return `${rounded.toFixed(1)}×`;
}
