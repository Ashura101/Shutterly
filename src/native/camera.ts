import NativeCamera, {
  type CameraCapabilityMatrixPayload,
  type CameraDeviceCapabilityPayload,
  type CameraExtensionStatusPayload,
  type CameraFloatRangePayload,
  type CameraIntRangePayload,
  type CameraLongRangePayload,
  type CameraManualSensorPayload,
  type CameraPreviewStatusPayload,
  type CameraSizePayload,
  type CameraStreamCapabilityPayload,
  type SmokeCaptureResultPayload,
  type Spec as NativeCameraSpec,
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

export type CameraLensFacing = 'BACK' | 'FRONT';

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
