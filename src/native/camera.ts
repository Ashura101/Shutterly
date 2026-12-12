import type { EventSubscription } from 'react-native';
import NativeCamera, {
  type CameraCapabilityMatrixPayload,
  type CameraDeviceCapabilityPayload,
  type CameraExposureStatePayload,
  type CameraExtensionStatusPayload,
  type CameraFlashStatePayload,
  type CameraFloatRangePayload,
  type CameraFocusStatePayload,
  type CameraIntRangePayload,
  type CameraLongRangePayload,
  type CameraManualSensorPayload,
  type CameraPreviewStatusPayload,
  type CameraSizePayload,
  type CameraStateChangedEventPayload,
  type CameraStreamCapabilityPayload,
  type CameraZoomStatePayload,
  type FocusStateChangedEventPayload,
  type SmokeCaptureResultPayload,
  type Spec as NativeCameraSpec,
  type ZoomChangedEventPayload,
} from './specs/NativeCamera';
import { NativeBridgeUnavailableError } from './diagnostics';

export type CameraSize = CameraSizePayload;
export type CameraIntRange = CameraIntRangePayload;
export type CameraLongRange = CameraLongRangePayload;
export type CameraFloatRange = CameraFloatRangePayload;
export type CameraStreamCapability = CameraStreamCapabilityPayload;
export type CameraManualSensor = CameraManualSensorPayload;
export type CameraExtensionStatus = CameraExtensionStatusPayload;
export type CameraDeviceCapability = CameraDeviceCapabilityPayload;
export type CameraCapabilityMatrix = CameraCapabilityMatrixPayload;
export type CameraPreviewStatus = CameraPreviewStatusPayload;
export type SmokeCaptureResult = SmokeCaptureResultPayload;
export type CameraZoomState = CameraZoomStatePayload;
export type CameraExposureState = CameraExposureStatePayload;
export type ZoomChangedEvent = ZoomChangedEventPayload;

export type CameraLensFacing = 'BACK' | 'FRONT';
export type CameraFlashMode = 'OFF' | 'AUTO' | 'ON' | 'TORCH';
export type CameraFocusState =
  | 'IDLE'
  | 'FOCUSING'
  | 'LOCKED'
  | 'FAILED'
  | 'FIXED_FOCUS'
  | 'UNSUPPORTED';
export type CameraSessionLifecycleState =
  | 'IDLE'
  | 'OPENING'
  | 'PREVIEWING'
  | 'CAPTURING'
  | 'RECORDING'
  | 'RECOVERING'
  | 'ERROR';

export type CameraFocusStateResult = Omit<CameraFocusStatePayload, 'state'> & {
  state: CameraFocusState;
};

export type CameraFlashState = Omit<
  CameraFlashStatePayload,
  'requestedMode' | 'activeMode'
> & {
  requestedMode: CameraFlashMode;
  activeMode: CameraFlashMode;
};

export type CameraStateChangedEvent = Omit<
  CameraStateChangedEventPayload,
  'sessionState'
> & {
  sessionState: CameraSessionLifecycleState;
};

export type FocusStateChangedEvent = Omit<
  FocusStateChangedEventPayload,
  'state'
> & {
  state: CameraFocusState;
};

export function isNativeCameraAvailable(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): boolean {
  return nativeModule != null;
}

export function normalizeCameraCapabilityMatrix(
  payload: CameraCapabilityMatrixPayload,
): CameraCapabilityMatrix {
  return {
    generatedAtMs: Number.isFinite(payload.generatedAtMs)
      ? payload.generatedAtMs
      : 0,
    deviceManufacturer: normalizeLabel(payload.deviceManufacturer),
    deviceModel: normalizeLabel(payload.deviceModel),
    sdkInt: Number.isFinite(payload.sdkInt) ? Math.trunc(payload.sdkInt) : 0,
    logicalCameraIdCount: Number.isFinite(payload.logicalCameraIdCount)
      ? Math.trunc(payload.logicalCameraIdCount)
      : 0,
    totalEnumeratedCameraCount: Number.isFinite(
      payload.totalEnumeratedCameraCount,
    )
      ? Math.trunc(payload.totalEnumeratedCameraCount)
      : 0,
    cameraXAvailable: Boolean(payload.cameraXAvailable),
    cameraXExtensionsAvailable: Boolean(payload.cameraXExtensionsAvailable),
    ...(payload.cameraXError ? { cameraXError: payload.cameraXError } : {}),
    cameras: Array.isArray(payload.cameras)
      ? payload.cameras.map(normalizeDeviceCapability)
      : [],
  };
}

export async function getCameraCapabilities(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<CameraCapabilityMatrix> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.getCameraCapabilities();
  return normalizeCameraCapabilityMatrix(payload);
}

export async function startCameraPreview(
  options: { cameraId?: string; lensFacing?: CameraLensFacing } = {},
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<CameraPreviewStatus> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const trimmedId = options.cameraId?.trim();
  return nativeModule.startPreview(
    trimmedId && trimmedId.length > 0 ? trimmedId : undefined,
    options.lensFacing ?? 'BACK',
  );
}

export async function stopCameraPreview(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<CameraPreviewStatus> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  return nativeModule.stopPreview();
}

export async function captureSmokePhoto(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<SmokeCaptureResult> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  return nativeModule.captureSmokePhoto();
}

export function clampZoomRatio(
  zoomRatio: number,
  range?: CameraFloatRange,
): number {
  const min = range && Number.isFinite(range.min) ? range.min : 1.0;
  const max =
    range && Number.isFinite(range.max) ? Math.max(min, range.max) : min;
  if (!Number.isFinite(zoomRatio)) {
    return min;
  }
  return Math.min(max, Math.max(min, zoomRatio));
}

export function clampLinearZoom(linearZoom: number): number {
  if (!Number.isFinite(linearZoom)) {
    return 0;
  }
  return Math.min(1, Math.max(0, linearZoom));
}

export function clampFocusPoint(
  normalizedX: number,
  normalizedY: number,
): { x: number; y: number } {
  const x = Number.isFinite(normalizedX)
    ? Math.min(1, Math.max(0, normalizedX))
    : 0.5;
  const y = Number.isFinite(normalizedY)
    ? Math.min(1, Math.max(0, normalizedY))
    : 0.5;
  return { x, y };
}

export function clampExposureCompensationIndex(
  index: number,
  range?: CameraIntRange,
): number {
  const min = range && Number.isFinite(range.min) ? Math.trunc(range.min) : 0;
  const max =
    range && Number.isFinite(range.max)
      ? Math.max(min, Math.trunc(range.max))
      : min;
  if (!Number.isFinite(index)) {
    return Math.min(max, Math.max(min, 0));
  }
  const rounded = Math.round(index);
  return Math.min(max, Math.max(min, rounded));
}

export async function setCameraZoomRatio(
  zoomRatio: number,
  options: { range?: CameraFloatRange } = {},
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<CameraZoomState> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const target = options.range
    ? clampZoomRatio(zoomRatio, options.range)
    : Number.isFinite(zoomRatio)
      ? zoomRatio
      : 1.0;
  const payload = await nativeModule.setZoomRatio(target);
  return normalizeCameraZoomState(payload);
}

export async function setCameraLinearZoom(
  linearZoom: number,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<CameraZoomState> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.setLinearZoom(clampLinearZoom(linearZoom));
  return normalizeCameraZoomState(payload);
}

export async function focusCameraAtPoint(
  normalizedX: number,
  normalizedY: number,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<CameraFocusStateResult> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const point = clampFocusPoint(normalizedX, normalizedY);
  const payload = await nativeModule.focusAtPoint(point.x, point.y);
  return normalizeCameraFocusState(payload);
}

export async function cancelCameraFocus(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<CameraFocusStateResult> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.cancelFocusAndMetering();
  return normalizeCameraFocusState(payload);
}

export async function setCameraExposureCompensation(
  index: number,
  options: { range?: CameraIntRange } = {},
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<CameraExposureState> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const target = options.range
    ? clampExposureCompensationIndex(index, options.range)
    : Number.isFinite(index)
      ? Math.round(index)
      : 0;
  const payload = await nativeModule.setExposureCompensationIndex(target);
  return normalizeCameraExposureState(payload);
}

export async function setCameraFlashMode(
  mode: CameraFlashMode,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<CameraFlashState> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.setFlashMode(mode);
  return normalizeCameraFlashState(payload);
}

export function addCameraStateListener(
  listener: (event: CameraStateChangedEvent) => void,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): EventSubscription {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  return nativeModule.onCameraStateChanged(payload => {
    listener(normalizeCameraStateChangedEvent(payload));
  });
}

export function addFocusStateListener(
  listener: (event: FocusStateChangedEvent) => void,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): EventSubscription {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  return nativeModule.onFocusStateChanged(payload => {
    listener(normalizeFocusStateChangedEvent(payload));
  });
}

export function addZoomChangedListener(
  listener: (event: ZoomChangedEvent) => void,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): EventSubscription {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  return nativeModule.onZoomChanged(payload => {
    listener(normalizeZoomChangedEvent(payload));
  });
}

export function normalizeCameraZoomState(
  payload: CameraZoomStatePayload,
): CameraZoomState {
  const minZoomRatio = Number.isFinite(payload.minZoomRatio)
    ? payload.minZoomRatio
    : 1.0;
  const maxZoomRatio = Number.isFinite(payload.maxZoomRatio)
    ? Math.max(minZoomRatio, payload.maxZoomRatio)
    : minZoomRatio;
  return {
    cameraId: normalizeLabel(payload.cameraId),
    zoomRatio: clampZoomRatio(payload.zoomRatio, {
      min: minZoomRatio,
      max: maxZoomRatio,
    }),
    linearZoom: clampLinearZoom(payload.linearZoom),
    minZoomRatio,
    maxZoomRatio,
    isFixedFocus: Boolean(payload.isFixedFocus),
  };
}

export function normalizeCameraFocusState(
  payload: CameraFocusStatePayload,
): CameraFocusStateResult {
  return {
    cameraId: normalizeLabel(payload.cameraId),
    state: normalizeFocusState(payload.state),
    ...(payload.normalizedX != null && Number.isFinite(payload.normalizedX)
      ? { normalizedX: clampLinearZoom(payload.normalizedX) }
      : {}),
    ...(payload.normalizedY != null && Number.isFinite(payload.normalizedY)
      ? { normalizedY: clampLinearZoom(payload.normalizedY) }
      : {}),
    isFixedFocus: Boolean(payload.isFixedFocus),
    ...(payload.isFocusSuccessful != null
      ? { isFocusSuccessful: Boolean(payload.isFocusSuccessful) }
      : {}),
    aeMetered: Boolean(payload.aeMetered),
  };
}

export function normalizeCameraExposureState(
  payload: CameraExposureStatePayload,
): CameraExposureState {
  const minIndex = Number.isFinite(payload.minIndex)
    ? Math.trunc(payload.minIndex)
    : 0;
  const maxIndex = Number.isFinite(payload.maxIndex)
    ? Math.max(minIndex, Math.trunc(payload.maxIndex))
    : minIndex;
  const stepEv = Number.isFinite(payload.stepEv) ? payload.stepEv : 0;
  const exposureCompensationIndex = clampExposureCompensationIndex(
    payload.exposureCompensationIndex,
    { min: minIndex, max: maxIndex },
  );
  return {
    cameraId: normalizeLabel(payload.cameraId),
    exposureCompensationIndex,
    minIndex,
    maxIndex,
    stepEv,
    exposureCompensationEv: Number.isFinite(payload.exposureCompensationEv)
      ? payload.exposureCompensationEv
      : exposureCompensationIndex * stepEv,
    isSupported: Boolean(payload.isSupported),
  };
}

export function normalizeCameraFlashState(
  payload: CameraFlashStatePayload,
): CameraFlashState {
  return {
    cameraId: normalizeLabel(payload.cameraId),
    requestedMode: normalizeFlashMode(payload.requestedMode),
    activeMode: normalizeFlashMode(payload.activeMode),
    hasFlashUnit: Boolean(payload.hasFlashUnit),
    isTorchEnabled: Boolean(payload.isTorchEnabled),
  };
}

export function normalizeCameraStateChangedEvent(
  payload: CameraStateChangedEventPayload,
): CameraStateChangedEvent {
  return {
    sessionState: normalizeSessionState(payload.sessionState),
    isPreviewActive: Boolean(payload.isPreviewActive),
    ...(payload.activeCameraId
      ? { activeCameraId: normalizeLabel(payload.activeCameraId) }
      : {}),
    ...(payload.lensFacing
      ? { lensFacing: normalizeLabel(payload.lensFacing) }
      : {}),
    hasAttachedSurface: Boolean(payload.hasAttachedSurface),
    hasBoundImageCapture: Boolean(payload.hasBoundImageCapture),
    ...(payload.errorCode ? { errorCode: payload.errorCode.trim() } : {}),
    ...(payload.errorMessage ? { errorMessage: payload.errorMessage } : {}),
    ...(payload.recoverable != null
      ? { recoverable: Boolean(payload.recoverable) }
      : {}),
    ...(payload.recoveryAttempt != null &&
    Number.isFinite(payload.recoveryAttempt)
      ? { recoveryAttempt: Math.trunc(payload.recoveryAttempt) }
      : {}),
    timestampMs: Number.isFinite(payload.timestampMs) ? payload.timestampMs : 0,
  };
}

export function normalizeFocusStateChangedEvent(
  payload: FocusStateChangedEventPayload,
): FocusStateChangedEvent {
  return {
    ...(payload.cameraId
      ? { cameraId: normalizeLabel(payload.cameraId) }
      : {}),
    state: normalizeFocusState(payload.state),
    ...(payload.normalizedX != null && Number.isFinite(payload.normalizedX)
      ? { normalizedX: clampLinearZoom(payload.normalizedX) }
      : {}),
    ...(payload.normalizedY != null && Number.isFinite(payload.normalizedY)
      ? { normalizedY: clampLinearZoom(payload.normalizedY) }
      : {}),
    isFixedFocus: Boolean(payload.isFixedFocus),
    ...(payload.isFocusSuccessful != null
      ? { isFocusSuccessful: Boolean(payload.isFocusSuccessful) }
      : {}),
    aeMetered: Boolean(payload.aeMetered),
    timestampMs: Number.isFinite(payload.timestampMs) ? payload.timestampMs : 0,
  };
}

export function normalizeZoomChangedEvent(
  payload: ZoomChangedEventPayload,
): ZoomChangedEvent {
  const minZoomRatio = Number.isFinite(payload.minZoomRatio)
    ? payload.minZoomRatio
    : 1.0;
  const maxZoomRatio = Number.isFinite(payload.maxZoomRatio)
    ? Math.max(minZoomRatio, payload.maxZoomRatio)
    : minZoomRatio;
  return {
    cameraId: normalizeLabel(payload.cameraId),
    zoomRatio: clampZoomRatio(payload.zoomRatio, {
      min: minZoomRatio,
      max: maxZoomRatio,
    }),
    linearZoom: clampLinearZoom(payload.linearZoom),
    minZoomRatio,
    maxZoomRatio,
    isFixedFocus: Boolean(payload.isFixedFocus),
    timestampMs: Number.isFinite(payload.timestampMs) ? payload.timestampMs : 0,
  };
}

function normalizeFlashMode(value: string | undefined): CameraFlashMode {
  const upper = value?.trim().toUpperCase();
  switch (upper) {
    case 'AUTO':
    case 'ON':
    case 'TORCH':
    case 'OFF':
      return upper;
    default:
      return 'OFF';
  }
}

function normalizeFocusState(value: string | undefined): CameraFocusState {
  const upper = value?.trim().toUpperCase();
  switch (upper) {
    case 'IDLE':
    case 'FOCUSING':
    case 'LOCKED':
    case 'FAILED':
    case 'FIXED_FOCUS':
    case 'UNSUPPORTED':
      return upper;
    default:
      return 'IDLE';
  }
}

function normalizeSessionState(
  value: string | undefined,
): CameraSessionLifecycleState {
  const upper = value?.trim().toUpperCase();
  switch (upper) {
    case 'IDLE':
    case 'OPENING':
    case 'PREVIEWING':
    case 'CAPTURING':
    case 'RECORDING':
    case 'RECOVERING':
    case 'ERROR':
      return upper;
    default:
      return 'IDLE';
  }
}

function normalizeDeviceCapability(
  device: CameraDeviceCapabilityPayload,
): CameraDeviceCapability {
  return {
    ...device,
    cameraId: normalizeLabel(device.cameraId),
    lensFacing: normalizeLabel(device.lensFacing),
    hardwareLevel: normalizeLabel(device.hardwareLevel),
    parentLogicalIds: Array.isArray(device.parentLogicalIds)
      ? device.parentLogicalIds
      : [],
    physicalCameraIds: Array.isArray(device.physicalCameraIds)
      ? device.physicalCameraIds
      : [],
    focalLengthsMm: Array.isArray(device.focalLengthsMm)
      ? device.focalLengthsMm
      : [],
    aperturesFNumber: Array.isArray(device.aperturesFNumber)
      ? device.aperturesFNumber
      : [],
    capabilities: Array.isArray(device.capabilities) ? device.capabilities : [],
    streamCapabilities: Array.isArray(device.streamCapabilities)
      ? device.streamCapabilities
      : [],
    maxResolutionStreamCapabilities: Array.isArray(
      device.maxResolutionStreamCapabilities,
    )
      ? device.maxResolutionStreamCapabilities
      : [],
    cameraXExtensions: Array.isArray(device.cameraXExtensions)
      ? device.cameraXExtensions
      : [],
  };
}

function normalizeLabel(value: string | undefined): string {
  const trimmed = value?.trim();
  return trimmed && trimmed.length > 0 ? trimmed : 'unknown';
}
