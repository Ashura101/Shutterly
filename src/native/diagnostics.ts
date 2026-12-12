import NativeDiagnostics, {
  type RuntimeDiagnosticsPayload,
  type Spec as NativeDiagnosticsSpec,
} from './specs/NativeDiagnostics';

export type RuntimeDiagnostics = {
  platform: string;
  manufacturer: string;
  model: string;
  brand: string;
  device: string;
  sdkInt: number;
  osRelease: string;
  supportedAbis: ReadonlyArray<string>;
  appVersion: string;
  buildType: string;
  newArchEnabled: boolean;
  runtimeTimestampMs: number;
  echo?: string;
};

export class NativeBridgeUnavailableError extends Error {
  readonly moduleName: string;

  constructor(moduleName: string) {
    super(`Native module "${moduleName}" is not available in this runtime.`);
    this.name = 'NativeBridgeUnavailableError';
    this.moduleName = moduleName;
  }
}

export function isNativeDiagnosticsAvailable(
  nativeModule: NativeDiagnosticsSpec | null | undefined = NativeDiagnostics,
): boolean {
  return nativeModule != null;
}

export function normalizeRuntimeDiagnostics(
  payload: RuntimeDiagnosticsPayload,
): RuntimeDiagnostics {
  const normalizedEcho = payload.echo?.trim();

  return {
    platform: normalizeString(payload.platform),
    manufacturer: normalizeString(payload.manufacturer),
    model: normalizeString(payload.model),
    brand: normalizeString(payload.brand),
    device: normalizeString(payload.device),
    sdkInt: Number.isFinite(payload.sdkInt) ? Math.trunc(payload.sdkInt) : 0,
    osRelease: normalizeString(payload.osRelease),
    supportedAbis: Array.isArray(payload.supportedAbis)
      ? payload.supportedAbis
          .map(abi => abi.trim())
          .filter(abi => abi.length > 0)
      : [],
    appVersion: normalizeString(payload.appVersion),
    buildType: normalizeString(payload.buildType),
    newArchEnabled: Boolean(payload.newArchEnabled),
    runtimeTimestampMs: Number.isFinite(payload.runtimeTimestampMs)
      ? payload.runtimeTimestampMs
      : 0,
    ...(normalizedEcho ? { echo: normalizedEcho } : {}),
  };
}

export async function getRuntimeDiagnostics(
  echo?: string,
  nativeModule: NativeDiagnosticsSpec | null | undefined = NativeDiagnostics,
): Promise<RuntimeDiagnostics> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeDiagnostics');
  }

  const trimmedEcho = echo?.trim();
  const payload = await nativeModule.getRuntimeDiagnostics(
    trimmedEcho && trimmedEcho.length > 0 ? trimmedEcho : undefined,
  );
  return normalizeRuntimeDiagnostics(payload);
}

function normalizeString(value: string | undefined): string {
  const trimmed = value?.trim();
  return trimmed && trimmed.length > 0 ? trimmed : 'unknown';
}
