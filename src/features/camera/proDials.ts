import {
  clampColorTemperatureKelvin,
  clampIso,
  clampShutterSpeedNs,
  type CameraIntRange,
  type CameraLongRange,
  type CameraWhiteBalanceMode,
} from '../../native';

const STANDARD_ISO_STOPS: ReadonlyArray<number> = [
  25, 32, 40, 50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800,
  1000, 1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400, 12800,
];

const STANDARD_SHUTTER_NS_STOPS: ReadonlyArray<number> = [
  50_000, // 1/20000s
  62_500, // 1/16000s
  83_333, // 1/12000s
  125_000, // 1/8000s
  250_000, // 1/4000s
  500_000, // 1/2000s
  1_000_000, // 1/1000s
  2_000_000, // 1/500s
  4_000_000, // 1/250s
  8_000_000, // 1/125s
  16_666_667, // 1/60s
  33_333_333, // 1/30s
  66_666_667, // 1/15s
  125_000_000, // 1/8s
  150_000_000, // ~1/6.7s (S25 max)
  250_000_000, // 1/4s
  500_000_000, // 0.5s
  1_000_000_000, // 1s
  2_000_000_000, // 2s
  4_000_000_000, // 4s
];

/** Builds ordered discrete ISO stops bounded strictly within `range` (always including min & max). */
export function buildIsoStops(range?: CameraIntRange): number[] {
  if (!range || range.min > range.max) {
    return [100, 200, 400, 800, 1600, 3200];
  }
  const min = Math.max(1, Math.trunc(range.min));
  const max = Math.max(min, Math.trunc(range.max));
  const set = new Set<number>([min, max]);
  for (const stop of STANDARD_ISO_STOPS) {
    if (stop >= min && stop <= max) {
      set.add(stop);
    }
  }
  return Array.from(set).sort((a, b) => a - b);
}

/** Builds ordered shutter speed stops (ns) bounded strictly within `range` (including min & max). */
export function buildShutterStopsNs(range?: CameraLongRange): number[] {
  if (!range || range.min > range.max) {
    return [
      250_000, 1_000_000, 4_000_000, 16_666_667, 33_333_333, 125_000_000,
    ];
  }
  const min = Math.max(1, Math.trunc(range.min));
  const max = Math.max(min, Math.trunc(range.max));
  const set = new Set<number>([min, max]);
  for (const stop of STANDARD_SHUTTER_NS_STOPS) {
    if (stop >= min && stop <= max) {
      set.add(stop);
    }
  }
  return Array.from(set).sort((a, b) => a - b);
}

/** Maps an ISO value to the closest stop index for logarithmic slider positioning. */
export function findClosestStopIndex(stops: ReadonlyArray<number>, value: number): number {
  if (stops.length === 0) {
    return 0;
  }
  let bestIdx = 0;
  let bestDiff = Number.POSITIVE_INFINITY;
  for (let i = 0; i < stops.length; i += 1) {
    const diff = Math.abs(stops[i] - value);
    if (diff < bestDiff) {
      bestDiff = diff;
      bestIdx = i;
    }
  }
  return bestIdx;
}

/** Clamps a requested ISO stop and ensures it stays inside `range`. */
export function resolveClampedIso(iso: number, range?: CameraIntRange): number {
  return clampIso(iso, range);
}

/** Clamps a requested shutter speed (ns) inside `range`. */
export function resolveClampedShutterNs(
  shutterNs: number,
  range?: CameraLongRange,
): number {
  return clampShutterSpeedNs(shutterNs, range);
}

/** Clamps a requested Kelvin WB value inside `range`. */
export function resolveClampedKelvin(
  kelvin: number,
  range?: CameraIntRange,
): number {
  return clampColorTemperatureKelvin(kelvin, range);
}

/** Short display label for Camera2 AWB presets. */
export function formatWhiteBalanceChipLabel(mode: CameraWhiteBalanceMode): string {
  switch (mode) {
    case 'AUTO':
      return 'AWB';
    case 'INCANDESCENT':
      return 'Tungsten';
    case 'FLUORESCENT':
      return 'Fluorescent';
    case 'WARM_FLUORESCENT':
      return 'Warm Fl.';
    case 'DAYLIGHT':
      return 'Daylight';
    case 'CLOUDY_DAYLIGHT':
      return 'Cloudy';
    case 'TWILIGHT':
      return 'Twilight';
    case 'SHADE':
      return 'Shade';
    case 'MANUAL':
      return 'Kelvin';
  }
}