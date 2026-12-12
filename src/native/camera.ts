import type { EventSubscription } from 'react-native';
import NativeCamera, {
  type ApplyProPresetResultPayload,
  type AudioInputDevicePayload,
  type AudioInputsSnapshotPayload,
  type BurstCaptureEventPayload,
  type BurstCaptureOptionsPayload,
  type BurstCaptureResultPayload,
  type BurstCaptureStatusPayload,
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
  type CameraPreferencesPatchPayload,
  type CameraPreferencesPayload,
  type CameraPreviewStatusPayload,
  type CameraSizePayload,
  type CameraStateChangedEventPayload,
  type CameraStreamCapabilityPayload,
  type CameraZoomStatePayload,
  type DeviceOrientationEventPayload,
  type FocusStateChangedEventPayload,
  type HistogramUpdatedEventPayload,
  type MonitoringConfigPatchPayload,
  type MonitoringStatusPayload,
  type PhotoCaptureResultPayload,
  type PreservedExifMetadataPayload,
  type ProControlStatePayload,
  type ProControlsPatchPayload,
  type ProPresetCameraSettingsPayload,
  type ProPresetVideoSettingsPayload,
  type ProShootingPresetPayload,
  type ProTelemetryEventPayload,
  type RggbGainsPayload,
  type SaveProPresetRequestPayload,
  type SelectManualLensOptionsPayload,
  type ShutterEventPayload,
  type SmokeCaptureResultPayload,
  type Spec as NativeCameraSpec,
  type StillCaptureConfigPatchPayload,
  type StillCaptureConfigPayload,
  type VideoCapabilitiesSummaryPayload,
  type VideoConfigPatchPayload,
  type VideoConfigPayload,
  type VideoRecordingEventPayload,
  type VideoRecordingResultPayload,
  type VideoRecordingStatusPayload,
  type ZoomChangedEventPayload,
} from './specs/NativeCamera';
import { NativeBridgeUnavailableError } from './diagnostics';

export type CameraSize = CameraSizePayload;
export type CameraIntRange = CameraIntRangePayload;
export type CameraLongRange = CameraLongRangePayload;
export type CameraFloatRange = CameraFloatRangePayload;
export type CameraStreamCapability = CameraStreamCapabilityPayload;
export type CameraManualSensor = CameraManualSensorPayload;
export type CameraVideoCapabilities = VideoCapabilitiesSummaryPayload;
export type CameraExtensionStatus = CameraExtensionStatusPayload;
export type CameraDeviceCapability = CameraDeviceCapabilityPayload;
export type CameraCapabilityMatrix = CameraCapabilityMatrixPayload;
export type CameraPreviewStatus = CameraPreviewStatusPayload;
export type SmokeCaptureResult = SmokeCaptureResultPayload;
export type CameraZoomState = CameraZoomStatePayload;
export type CameraExposureState = CameraExposureStatePayload;
export type ZoomChangedEvent = ZoomChangedEventPayload;
export type PreservedExifMetadata = PreservedExifMetadataPayload;

export type CameraLensFacing = 'BACK' | 'FRONT';
export type CameraFlashMode = 'OFF' | 'AUTO' | 'ON' | 'TORCH';
export type CameraAspectRatio = 'full' | '4:3' | '16:9' | '1:1';
export type CameraTimerSeconds = 0 | 3 | 10;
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

export type FocusPeakingColor =
  | 'RED'
  | 'GREEN'
  | 'BLUE'
  | 'YELLOW'
  | 'CYAN'
  | 'WHITE';

export type MonitoringConfigPatch = {
  histogramEnabled?: boolean;
  rgbHistogramEnabled?: boolean;
  focusPeakingEnabled?: boolean;
  focusPeakingColor?: FocusPeakingColor;
  focusPeakingSensitivity?: number;
  zebraEnabled?: boolean;
  zebraThreshold?: number;
};

export type MonitoringStatus = Omit<
  MonitoringStatusPayload,
  'focusPeakingColor'
> & {
  focusPeakingColor: FocusPeakingColor;
};

export type HistogramUpdatedEvent = HistogramUpdatedEventPayload;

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
  'sessionState' | 'activeCaptureFormat'
> & {
  sessionState: CameraSessionLifecycleState;
  activeCaptureFormat?: StillCaptureFormat;
};

export type FocusStateChangedEvent = Omit<
  FocusStateChangedEventPayload,
  'state'
> & {
  state: CameraFocusState;
};

export type StillCaptureFormat = 'JPEG' | 'RAW' | 'JPEG_RAW' | 'HEIF';

export type StillResolutionOption = {
  width: number;
  height: number;
  megapixels: number;
  aspectRatio: CameraAspectRatio;
  captureWidth: number;
  captureHeight: number;
};

export type StillCaptureConfig = Omit<
  StillCaptureConfigPayload,
  'format' | 'aspectRatio'
> & {
  format: StillCaptureFormat;
  aspectRatio: CameraAspectRatio;
};

export type StillCaptureConfigPatch = {
  format?: StillCaptureFormat;
  proPhotoMode?: boolean;
  fullResolution?: boolean;
  targetResolution?: CameraSize;
  clearTargetResolution?: boolean;
  aspectRatio?: CameraAspectRatio;
};

export type BurstCaptureState =
  | 'IDLE'
  | 'STARTING'
  | 'CAPTURING'
  | 'FINISHING'
  | 'COMPLETED'
  | 'CANCELLED'
  | 'ERROR';

export type BurstCaptureOptions = {
  aspectRatio?: CameraAspectRatio;
  flashMode?: CameraFlashMode;
  rotationDegrees?: number;
  maxFrames?: number;
  format?: StillCaptureFormat;
  targetResolution?: CameraSize;
};

export type BurstCaptureStatus = Omit<
  BurstCaptureStatusPayload,
  'state' | 'lensFacing' | 'captureFormat'
> & {
  state: BurstCaptureState;
  lensFacing?: CameraLensFacing;
  captureFormat: StillCaptureFormat;
};

export type BurstCaptureEvent = Omit<
  BurstCaptureEventPayload,
  'state' | 'lensFacing' | 'captureFormat'
> & {
  state: BurstCaptureState;
  lensFacing: CameraLensFacing;
  captureFormat: StillCaptureFormat;
};

export type BurstCaptureResult = Omit<
  BurstCaptureResultPayload,
  'state' | 'lensFacing' | 'captureFormat' | 'items'
> & {
  state: BurstCaptureState;
  lensFacing: CameraLensFacing;
  captureFormat: StillCaptureFormat;
  items: ReadonlyArray<PhotoCaptureResult>;
};

export type CapturePhotoOptions = {
  aspectRatio?: CameraAspectRatio;
  flashMode?: CameraFlashMode;
  rotationDegrees?: number;
  format?: StillCaptureFormat;
  targetResolution?: CameraSize;
};

export type PhotoCaptureResult = Omit<
  PhotoCaptureResultPayload,
  'lensFacing' | 'aspectRatio' | 'flashMode' | 'captureFormat'
> & {
  lensFacing: CameraLensFacing;
  aspectRatio: CameraAspectRatio;
  flashMode: CameraFlashMode;
  captureFormat?: StillCaptureFormat;
};

export type CameraPreferences = Omit<
  CameraPreferencesPayload,
  'lensFacing' | 'aspectRatio' | 'timerSeconds' | 'flashMode'
> & {
  lensFacing: CameraLensFacing;
  aspectRatio: CameraAspectRatio;
  timerSeconds: CameraTimerSeconds;
  flashMode: CameraFlashMode;
};

export type CameraPreferencesPatch = {
  activeCameraId?: string;
  clearActiveCameraId?: boolean;
  lensFacing?: CameraLensFacing;
  aspectRatio?: CameraAspectRatio;
  timerSeconds?: CameraTimerSeconds;
  flashMode?: CameraFlashMode;
  gridEnabled?: boolean;
  levelEnabled?: boolean;
};

export type ShutterEvent = Omit<
  ShutterEventPayload,
  'lensFacing' | 'aspectRatio' | 'flashMode'
> & {
  lensFacing: CameraLensFacing;
  aspectRatio: CameraAspectRatio;
  flashMode: CameraFlashMode;
};

export type CameraVideoRecordingState =
  | 'IDLE'
  | 'STARTING'
  | 'RECORDING'
  | 'PAUSED'
  | 'FINALIZING'
  | 'FINALIZED'
  | 'ERROR';

export type StartVideoRecordingOptions = {
  enableAudio?: boolean;
  rotationDegrees?: number;
  audioInputId?: string;
};

export type VideoResolutionPreset = '720P' | '1080P' | '4K' | '8K';
export type VideoCodec = 'H264' | 'HEVC';
export type VideoBitrateTier = 'LOW' | 'STANDARD' | 'HIGH' | 'PRO';
export type VideoStabilizationMode = 'OFF' | 'EIS' | 'OIS' | 'OIS_EIS';
export type VideoHdrMode = 'SDR' | 'HLG10' | 'HDR10';
export type VideoFrameRateOption = 24 | 30 | 60;
export type AudioInputType = 'AUTO' | 'BUILTIN' | 'WIRED' | 'USB' | 'BLUETOOTH';

export type VideoConfigPatch = {
  resolution?: VideoResolutionPreset;
  fps?: VideoFrameRateOption;
  stabilizationMode?: VideoStabilizationMode;
  codec?: VideoCodec;
  bitrateTier?: VideoBitrateTier;
  hdrMode?: VideoHdrMode;
  audioInputId?: string;
};

export type VideoConfig = {
  cameraId?: string;
  resolution: VideoResolutionPreset;
  fps: VideoFrameRateOption;
  stabilizationMode: VideoStabilizationMode;
  codec: VideoCodec;
  bitrateTier: VideoBitrateTier;
  targetBitrateBps: number;
  hdrMode: VideoHdrMode;
  audioInputId: string;
  supportedResolutions: ReadonlyArray<VideoResolutionPreset>;
  supportedFrameRates: ReadonlyArray<VideoFrameRateOption>;
  supportedStabilizationModes: ReadonlyArray<VideoStabilizationMode>;
  supportedCodecs: ReadonlyArray<VideoCodec>;
  supportedHdrModes: ReadonlyArray<VideoHdrMode>;
};

export type AudioInputDevice = Omit<AudioInputDevicePayload, 'type'> & {
  type: AudioInputType;
};

export type AudioInputsSnapshot = Omit<
  AudioInputsSnapshotPayload,
  'devices' | 'activeInputType'
> & {
  devices: ReadonlyArray<AudioInputDevice>;
  activeInputType: AudioInputType;
};

export type ProPresetCameraSettings = ProPresetCameraSettingsPayload;
export type ProPresetVideoSettings = ProPresetVideoSettingsPayload;
export type ProShootingPreset = ProShootingPresetPayload;
export type SaveProPresetRequest = SaveProPresetRequestPayload;

export type ApplyProPresetResult = {
  preset: ProShootingPreset;
  proControls: ProControlState;
  stillConfig: StillCaptureConfig;
  videoConfig: VideoConfig;
};

export type VideoRecordingStatus = Omit<
  VideoRecordingStatusPayload,
  'state' | 'lensFacing'
> & {
  state: CameraVideoRecordingState;
  lensFacing?: CameraLensFacing;
};

export type VideoRecordingResult = Omit<
  VideoRecordingResultPayload,
  'lensFacing'
> & {
  lensFacing: CameraLensFacing;
};

export type VideoRecordingEvent = Omit<
  VideoRecordingEventPayload,
  'state' | 'lensFacing'
> & {
  state: CameraVideoRecordingState;
  lensFacing?: CameraLensFacing;
};

export type DeviceOrientationQuarterTurn = 0 | 90 | 180 | 270;

export type DeviceOrientationEvent = Omit<
  DeviceOrientationEventPayload,
  'orientationDegrees'
> & {
  orientationDegrees: DeviceOrientationQuarterTurn;
};

export type ProControlMode = 'AUTO' | 'MANUAL';
export type CameraWhiteBalanceMode =
  | 'AUTO'
  | 'INCANDESCENT'
  | 'FLUORESCENT'
  | 'WARM_FLUORESCENT'
  | 'DAYLIGHT'
  | 'CLOUDY_DAYLIGHT'
  | 'TWILIGHT'
  | 'SHADE'
  | 'MANUAL';

export type RggbGains = RggbGainsPayload;

export type ProControlsPatch = {
  isoMode?: ProControlMode;
  manualIso?: number;
  shutterMode?: ProControlMode;
  manualShutterSpeedNs?: number;
  focusMode?: ProControlMode;
  manualFocusDistanceDiopters?: number;
  wbMode?: CameraWhiteBalanceMode;
  colorTemperatureKelvin?: number;
  rggbGains?: RggbGains;
  afLocked?: boolean;
  aeLocked?: boolean;
};

export type ProControlState = Omit<
  ProControlStatePayload,
  'isoMode' | 'shutterMode' | 'focusMode' | 'wbMode'
> & {
  isoMode: ProControlMode;
  shutterMode: ProControlMode;
  focusMode: ProControlMode;
  wbMode: CameraWhiteBalanceMode;
};

export type SelectManualLensOptions = SelectManualLensOptionsPayload;

export type ProTelemetryEvent = Omit<
  ProTelemetryEventPayload,
  'isoMode' | 'shutterMode' | 'focusMode' | 'wbMode'
> & {
  isoMode: ProControlMode;
  shutterMode: ProControlMode;
  focusMode: ProControlMode;
  wbMode: CameraWhiteBalanceMode;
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

export function clampIso(iso: number, range?: CameraIntRange): number {
  const min =
    range && Number.isFinite(range.min) ? Math.max(1, Math.trunc(range.min)) : 100;
  const max =
    range && Number.isFinite(range.max)
      ? Math.max(min, Math.trunc(range.max))
      : min;
  if (!Number.isFinite(iso)) {
    return min;
  }
  return Math.min(max, Math.max(min, Math.round(iso)));
}

export function clampShutterSpeedNs(
  shutterNs: number,
  range?: CameraLongRange,
): number {
  const min =
    range && Number.isFinite(range.min) ? Math.max(1, Math.trunc(range.min)) : 1_000_000;
  const max =
    range && Number.isFinite(range.max)
      ? Math.max(min, Math.trunc(range.max))
      : min;
  if (!Number.isFinite(shutterNs)) {
    return min;
  }
  return Math.min(max, Math.max(min, Math.round(shutterNs)));
}

export function clampFocusDistanceDiopters(
  diopters: number,
  minFocusDistanceDiopters?: number,
): number {
  const max =
    minFocusDistanceDiopters != null &&
    Number.isFinite(minFocusDistanceDiopters) &&
    minFocusDistanceDiopters > 0
      ? minFocusDistanceDiopters
      : 0;
  if (!Number.isFinite(diopters) || max <= 0) {
    return 0;
  }
  return Math.min(max, Math.max(0, diopters));
}

export function clampColorTemperatureKelvin(
  kelvin: number,
  range?: CameraIntRange,
): number {
  const min =
    range && Number.isFinite(range.min) ? Math.max(1000, Math.trunc(range.min)) : 2000;
  const max =
    range && Number.isFinite(range.max)
      ? Math.max(min, Math.trunc(range.max))
      : 10000;
  if (!Number.isFinite(kelvin)) {
    return Math.min(max, Math.max(min, 5500));
  }
  return Math.min(max, Math.max(min, Math.round(kelvin)));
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

export async function setCameraAspectRatio(
  aspectRatio: CameraAspectRatio,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<CameraPreviewStatus> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  return nativeModule.setAspectRatio(aspectRatio);
}

export async function capturePhoto(
  options: CapturePhotoOptions = {},
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<PhotoCaptureResult> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.capturePhoto({
    ...(options.aspectRatio != null ? { aspectRatio: options.aspectRatio } : {}),
    ...(options.flashMode != null ? { flashMode: options.flashMode } : {}),
    ...(options.rotationDegrees != null &&
    Number.isFinite(options.rotationDegrees)
      ? { rotationDegrees: Math.round(options.rotationDegrees) }
      : {}),
    ...(options.format != null ? { format: options.format } : {}),
    ...(options.targetResolution != null
      ? { targetResolution: normalizeSize(options.targetResolution) }
      : {}),
  });
  return normalizePhotoCaptureResult(payload);
}

export function getSupportedStillResolutions(
  device: CameraDeviceCapability | undefined,
  aspectRatio: CameraAspectRatio,
): StillResolutionOption[] {
  const jpegStream = device?.streamCapabilities?.find(
    stream => stream.formatName === 'JPEG',
  );
  const rawSizes = jpegStream?.resolutions ?? jpegStream?.sampleResolutions ?? [];
  const validSizes = rawSizes.filter(
    size =>
      Number.isFinite(size.width) &&
      Number.isFinite(size.height) &&
      size.width > 0 &&
      size.height > 0,
  );
  if (validSizes.length === 0) {
    return [];
  }

  const ratioTolerance = 0.04;
  const filterByTargetRatio = (
    targetRatio: number,
    label: CameraAspectRatio,
  ): StillResolutionOption[] => {
    const seen = new Set<string>();
    const filtered: StillResolutionOption[] = [];
    for (const size of validSizes) {
      const longSide = Math.max(size.width, size.height);
      const shortSide = Math.min(size.width, size.height);
      if (shortSide <= 0) continue;
      const ratio = longSide / shortSide;
      if (Math.abs(ratio - targetRatio) / targetRatio > ratioTolerance) continue;
      const key = `${size.width}x${size.height}`;
      if (seen.has(key)) continue;
      seen.add(key);
      filtered.push({
        width: size.width,
        height: size.height,
        megapixels: size.megapixels,
        aspectRatio: label,
        captureWidth: size.width,
        captureHeight: size.height,
      });
    }
    return filtered.sort((a, b) => b.width * b.height - a.width * a.height);
  };

  if (aspectRatio === '16:9') {
    return filterByTargetRatio(16 / 9, '16:9');
  }
  if (aspectRatio === 'full') {
    const seen = new Set<string>();
    const all: StillResolutionOption[] = [];
    for (const size of validSizes) {
      const key = `${size.width}x${size.height}`;
      if (seen.has(key)) continue;
      seen.add(key);
      all.push({
        width: size.width,
        height: size.height,
        megapixels: size.megapixels,
        aspectRatio: 'full',
        captureWidth: size.width,
        captureHeight: size.height,
      });
    }
    return all.sort((a, b) => b.width * b.height - a.width * a.height);
  }
  if (aspectRatio === '1:1') {
    const map = new Map<string, StillResolutionOption>();
    for (const sq of filterByTargetRatio(1, '1:1')) {
      const side = Math.min(sq.width, sq.height);
      const key = `${side}x${side}`;
      map.set(key, {
        width: side,
        height: side,
        megapixels: Math.round(((side * side) / 1_000_000) * 100) / 100,
        aspectRatio: '1:1',
        captureWidth: sq.captureWidth,
        captureHeight: sq.captureHeight,
      });
    }
    for (const opt of filterByTargetRatio(4 / 3, '4:3')) {
      const side = Math.min(opt.width, opt.height);
      const key = `${side}x${side}`;
      if (!map.has(key)) {
        map.set(key, {
          width: side,
          height: side,
          megapixels: Math.round(((side * side) / 1_000_000) * 100) / 100,
          aspectRatio: '1:1',
          captureWidth: opt.captureWidth,
          captureHeight: opt.captureHeight,
        });
      }
    }
    return Array.from(map.values()).sort(
      (a, b) => b.width * b.height - a.width * a.height,
    );
  }
  return filterByTargetRatio(4 / 3, '4:3');
}

export async function getStillCaptureConfig(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<StillCaptureConfig> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.getStillCaptureConfig();
  return normalizeStillCaptureConfig(payload);
}

export async function setStillCaptureConfig(
  patch: StillCaptureConfigPatch,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<StillCaptureConfig> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payloadPatch: StillCaptureConfigPatchPayload = {
    ...(patch.format !== undefined ? { format: patch.format } : {}),
    ...(patch.proPhotoMode !== undefined
      ? { proPhotoMode: Boolean(patch.proPhotoMode) }
      : {}),
    ...(patch.fullResolution !== undefined
      ? { fullResolution: Boolean(patch.fullResolution) }
      : {}),
    ...(patch.targetResolution !== undefined
      ? { targetResolution: normalizeSize(patch.targetResolution) }
      : {}),
    ...(patch.clearTargetResolution !== undefined
      ? { clearTargetResolution: Boolean(patch.clearTargetResolution) }
      : {}),
    ...(patch.aspectRatio !== undefined ? { aspectRatio: patch.aspectRatio } : {}),
  };
  const payload = await nativeModule.setStillCaptureConfig(payloadPatch);
  return normalizeStillCaptureConfig(payload);
}

export async function startBurstCapture(
  options: BurstCaptureOptions = {},
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<BurstCaptureStatus> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payloadOptions: BurstCaptureOptionsPayload = {
    ...(options.aspectRatio !== undefined
      ? { aspectRatio: options.aspectRatio }
      : {}),
    ...(options.flashMode !== undefined ? { flashMode: options.flashMode } : {}),
    ...(options.rotationDegrees !== undefined &&
    Number.isFinite(options.rotationDegrees)
      ? { rotationDegrees: Math.round(options.rotationDegrees) }
      : {}),
    ...(options.maxFrames !== undefined && Number.isFinite(options.maxFrames)
      ? { maxFrames: Math.max(1, Math.round(options.maxFrames)) }
      : {}),
    ...(options.format !== undefined ? { format: options.format } : {}),
    ...(options.targetResolution !== undefined
      ? { targetResolution: normalizeSize(options.targetResolution) }
      : {}),
  };
  const payload = await nativeModule.startBurstCapture(payloadOptions);
  return normalizeBurstCaptureStatus(payload);
}

export async function stopBurstCapture(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<BurstCaptureResult> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.stopBurstCapture();
  return normalizeBurstCaptureResult(payload);
}

export async function getBurstCaptureStatus(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<BurstCaptureStatus> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.getBurstCaptureStatus();
  return normalizeBurstCaptureStatus(payload);
}

export function addBurstCaptureListener(
  listener: (event: BurstCaptureEvent) => void,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): EventSubscription {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  return nativeModule.onBurstCaptureEvent(payload => {
    listener(normalizeBurstCaptureEvent(payload));
  });
}

export async function startVideoRecording(
  options: StartVideoRecordingOptions = {},
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<VideoRecordingStatus> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.startRecording({
    ...(options.enableAudio != null
      ? { enableAudio: Boolean(options.enableAudio) }
      : {}),
    ...(options.rotationDegrees != null &&
    Number.isFinite(options.rotationDegrees)
      ? { rotationDegrees: Math.round(options.rotationDegrees) }
      : {}),
    ...(options.audioInputId !== undefined
      ? { audioInputId: options.audioInputId.trim() }
      : {}),
  });
  return normalizeVideoRecordingStatus(payload);
}

export async function pauseVideoRecording(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<VideoRecordingStatus> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.pauseRecording();
  return normalizeVideoRecordingStatus(payload);
}

export async function resumeVideoRecording(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<VideoRecordingStatus> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.resumeRecording();
  return normalizeVideoRecordingStatus(payload);
}

export async function stopVideoRecording(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<VideoRecordingResult> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.stopRecording();
  return normalizeVideoRecordingResult(payload);
}

export async function getVideoRecordingStatus(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<VideoRecordingStatus> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.getRecordingStatus();
  return normalizeVideoRecordingStatus(payload);
}

export async function getCameraPreferences(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<CameraPreferences> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.getCameraPreferences();
  return normalizeCameraPreferences(payload);
}

export async function updateCameraPreferences(
  patch: CameraPreferencesPatch,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<CameraPreferences> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const normalizedPatch: CameraPreferencesPatchPayload = {
    ...(patch.activeCameraId !== undefined
      ? { activeCameraId: patch.activeCameraId.trim() }
      : {}),
    ...(patch.clearActiveCameraId !== undefined
      ? { clearActiveCameraId: Boolean(patch.clearActiveCameraId) }
      : {}),
    ...(patch.lensFacing !== undefined ? { lensFacing: patch.lensFacing } : {}),
    ...(patch.aspectRatio !== undefined
      ? { aspectRatio: patch.aspectRatio }
      : {}),
    ...(patch.timerSeconds !== undefined
      ? { timerSeconds: patch.timerSeconds }
      : {}),
    ...(patch.flashMode !== undefined ? { flashMode: patch.flashMode } : {}),
    ...(patch.gridEnabled !== undefined
      ? { gridEnabled: Boolean(patch.gridEnabled) }
      : {}),
    ...(patch.levelEnabled !== undefined
      ? { levelEnabled: Boolean(patch.levelEnabled) }
      : {}),
  };
  const payload = await nativeModule.updateCameraPreferences(normalizedPatch);
  return normalizeCameraPreferences(payload);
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

export function addShutterListener(
  listener: (event: ShutterEvent) => void,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): EventSubscription {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  return nativeModule.onShutter(payload => {
    listener(normalizeShutterEvent(payload));
  });
}

export function addVideoRecordingListener(
  listener: (event: VideoRecordingEvent) => void,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): EventSubscription {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  return nativeModule.onVideoRecordingEvent(payload => {
    listener(normalizeVideoRecordingEvent(payload));
  });
}

export async function startDeviceOrientationUpdates(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<boolean> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  return nativeModule.startOrientationUpdates();
}

export async function stopDeviceOrientationUpdates(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<void> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  return nativeModule.stopOrientationUpdates();
}

export function addDeviceOrientationListener(
  listener: (event: DeviceOrientationEvent) => void,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): EventSubscription {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  return nativeModule.onDeviceOrientationChanged(payload => {
    listener(normalizeDeviceOrientationEvent(payload));
  });
}

export async function getProControlState(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<ProControlState> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.getProControlState();
  return normalizeProControlState(payload);
}

export async function setProControls(
  patch: ProControlsPatch,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<ProControlState> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payloadPatch: ProControlsPatchPayload = {
    ...(patch.isoMode !== undefined ? { isoMode: patch.isoMode } : {}),
    ...(patch.manualIso !== undefined && Number.isFinite(patch.manualIso)
      ? { manualIso: Math.round(patch.manualIso) }
      : {}),
    ...(patch.shutterMode !== undefined
      ? { shutterMode: patch.shutterMode }
      : {}),
    ...(patch.manualShutterSpeedNs !== undefined &&
    Number.isFinite(patch.manualShutterSpeedNs)
      ? { manualShutterSpeedNs: Math.round(patch.manualShutterSpeedNs) }
      : {}),
    ...(patch.focusMode !== undefined ? { focusMode: patch.focusMode } : {}),
    ...(patch.manualFocusDistanceDiopters !== undefined &&
    Number.isFinite(patch.manualFocusDistanceDiopters)
      ? { manualFocusDistanceDiopters: patch.manualFocusDistanceDiopters }
      : {}),
    ...(patch.wbMode !== undefined ? { wbMode: patch.wbMode } : {}),
    ...(patch.colorTemperatureKelvin !== undefined &&
    Number.isFinite(patch.colorTemperatureKelvin)
      ? { colorTemperatureKelvin: Math.round(patch.colorTemperatureKelvin) }
      : {}),
    ...(patch.rggbGains !== undefined
      ? {
          rggbGains: {
            red: patch.rggbGains.red,
            greenEven: patch.rggbGains.greenEven,
            greenOdd: patch.rggbGains.greenOdd,
            blue: patch.rggbGains.blue,
          },
        }
      : {}),
    ...(patch.afLocked !== undefined
      ? { afLocked: Boolean(patch.afLocked) }
      : {}),
    ...(patch.aeLocked !== undefined
      ? { aeLocked: Boolean(patch.aeLocked) }
      : {}),
  };
  const payload = await nativeModule.setProControls(payloadPatch);
  return normalizeProControlState(payload);
}

export async function resetProControls(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<ProControlState> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.resetProControls();
  return normalizeProControlState(payload);
}

export async function selectManualLens(
  options: SelectManualLensOptions,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<CameraPreviewStatus> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const cameraId = options.cameraId.trim();
  return nativeModule.selectManualLens({
    cameraId,
    ...(options.zoomRatio != null && Number.isFinite(options.zoomRatio)
      ? { zoomRatio: options.zoomRatio }
      : {}),
  });
}

export function addProTelemetryListener(
  listener: (event: ProTelemetryEvent) => void,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): EventSubscription {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  return nativeModule.onProTelemetryChanged(payload => {
    listener(normalizeProTelemetryEvent(payload));
  });
}

export function clampFocusPeakingSensitivity(sensitivity: number): number {
  if (!Number.isFinite(sensitivity)) {
    return 0.5;
  }
  return Math.min(1.0, Math.max(0.1, sensitivity));
}

export function clampZebraThreshold(threshold: number): number {
  if (!Number.isFinite(threshold)) {
    return 0.95;
  }
  return Math.min(1.0, Math.max(0.7, threshold));
}

export async function getMonitoringConfig(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<MonitoringStatus> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.getMonitoringConfig();
  return normalizeMonitoringStatus(payload);
}

export async function setMonitoringConfig(
  patch: MonitoringConfigPatch,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<MonitoringStatus> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payloadPatch: MonitoringConfigPatchPayload = {
    ...(patch.histogramEnabled !== undefined
      ? { histogramEnabled: Boolean(patch.histogramEnabled) }
      : {}),
    ...(patch.rgbHistogramEnabled !== undefined
      ? { rgbHistogramEnabled: Boolean(patch.rgbHistogramEnabled) }
      : {}),
    ...(patch.focusPeakingEnabled !== undefined
      ? { focusPeakingEnabled: Boolean(patch.focusPeakingEnabled) }
      : {}),
    ...(patch.focusPeakingColor !== undefined
      ? { focusPeakingColor: patch.focusPeakingColor }
      : {}),
    ...(patch.focusPeakingSensitivity !== undefined &&
    Number.isFinite(patch.focusPeakingSensitivity)
      ? {
          focusPeakingSensitivity: clampFocusPeakingSensitivity(
            patch.focusPeakingSensitivity,
          ),
        }
      : {}),
    ...(patch.zebraEnabled !== undefined
      ? { zebraEnabled: Boolean(patch.zebraEnabled) }
      : {}),
    ...(patch.zebraThreshold !== undefined &&
    Number.isFinite(patch.zebraThreshold)
      ? { zebraThreshold: clampZebraThreshold(patch.zebraThreshold) }
      : {}),
  };
  const payload = await nativeModule.setMonitoringConfig(payloadPatch);
  return normalizeMonitoringStatus(payload);
}

export async function resetMonitoringConfig(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<MonitoringStatus> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.resetMonitoringConfig();
  return normalizeMonitoringStatus(payload);
}

export function addHistogramListener(
  listener: (event: HistogramUpdatedEvent) => void,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): EventSubscription {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  return nativeModule.onHistogramUpdated(payload => {
    listener(normalizeHistogramUpdatedEvent(payload));
  });
}

export async function getVideoConfig(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<VideoConfig> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.getVideoConfig();
  return normalizeVideoConfig(payload);
}

export async function setVideoConfig(
  patch: VideoConfigPatch,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<VideoConfig> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payloadPatch: VideoConfigPatchPayload = {
    ...(patch.resolution !== undefined ? { resolution: patch.resolution } : {}),
    ...(patch.fps !== undefined ? { fps: patch.fps } : {}),
    ...(patch.stabilizationMode !== undefined
      ? { stabilizationMode: patch.stabilizationMode }
      : {}),
    ...(patch.codec !== undefined ? { codec: patch.codec } : {}),
    ...(patch.bitrateTier !== undefined
      ? { bitrateTier: patch.bitrateTier }
      : {}),
    ...(patch.hdrMode !== undefined ? { hdrMode: patch.hdrMode } : {}),
    ...(patch.audioInputId !== undefined
      ? { audioInputId: patch.audioInputId.trim() }
      : {}),
  };
  const payload = await nativeModule.setVideoConfig(payloadPatch);
  return normalizeVideoConfig(payload);
}

export async function resetVideoConfig(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<VideoConfig> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.resetVideoConfig();
  return normalizeVideoConfig(payload);
}

export async function getAudioInputs(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<AudioInputsSnapshot> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.getAudioInputs();
  return normalizeAudioInputsSnapshot(payload);
}

export async function setPreferredAudioInput(
  inputId: string,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<AudioInputsSnapshot> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.setPreferredAudioInput(inputId.trim());
  return normalizeAudioInputsSnapshot(payload);
}

export function addAudioInputsListener(
  listener: (snapshot: AudioInputsSnapshot) => void,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): EventSubscription {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  return nativeModule.onAudioInputsChanged(payload => {
    listener(normalizeAudioInputsSnapshot(payload));
  });
}

export async function getProPresets(
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<ReadonlyArray<ProShootingPreset>> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const list = await nativeModule.getProPresets();
  return Array.isArray(list) ? list.map(normalizeProShootingPreset) : [];
}

export async function saveProPreset(
  request: SaveProPresetRequest,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<ProShootingPreset> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.saveProPreset({
    ...request,
    name: request.name.trim(),
  });
  return normalizeProShootingPreset(payload);
}

export async function saveCurrentAsProPreset(
  name: string,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<ProShootingPreset> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.saveCurrentAsProPreset(name.trim());
  return normalizeProShootingPreset(payload);
}

export async function applyProPreset(
  presetId: string,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<ApplyProPresetResult> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload: ApplyProPresetResultPayload =
    await nativeModule.applyProPreset(presetId.trim());
  return {
    preset: normalizeProShootingPreset(payload.preset),
    proControls: normalizeProControlState(payload.proControls),
    stillConfig: normalizeStillCaptureConfig(payload.stillConfig),
    videoConfig: normalizeVideoConfig(payload.videoConfig),
  };
}

export async function renameProPreset(
  presetId: string,
  newName: string,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<ProShootingPreset> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  const payload = await nativeModule.renameProPreset(
    presetId.trim(),
    newName.trim(),
  );
  return normalizeProShootingPreset(payload);
}

export async function deleteProPreset(
  presetId: string,
  nativeModule: NativeCameraSpec | null | undefined = NativeCamera,
): Promise<boolean> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeCamera');
  }
  return Boolean(await nativeModule.deleteProPreset(presetId.trim()));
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
    ...(payload.hasBoundVideoCapture != null
      ? { hasBoundVideoCapture: Boolean(payload.hasBoundVideoCapture) }
      : {}),
    ...(payload.hasBoundImageAnalysis != null
      ? { hasBoundImageAnalysis: Boolean(payload.hasBoundImageAnalysis) }
      : {}),
    ...(payload.activeCaptureFormat
      ? { activeCaptureFormat: normalizeStillCaptureFormat(payload.activeCaptureFormat) }
      : {}),
    ...(payload.isFullResStillMode != null
      ? { isFullResStillMode: Boolean(payload.isFullResStillMode) }
      : {}),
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

export function normalizePhotoCaptureResult(
  payload: PhotoCaptureResultPayload,
): PhotoCaptureResult {
  const exif = payload.exif ?? { orientation: 1, rotationDegrees: 0 };
  return {
    mediaUri: payload.mediaUri,
    ...(payload.thumbnailUri ? { thumbnailUri: payload.thumbnailUri } : {}),
    thumbnailWidth: Number.isFinite(payload.thumbnailWidth)
      ? Math.max(0, Math.trunc(payload.thumbnailWidth))
      : 0,
    thumbnailHeight: Number.isFinite(payload.thumbnailHeight)
      ? Math.max(0, Math.trunc(payload.thumbnailHeight))
      : 0,
    displayName: normalizeLabel(payload.displayName),
    relativePath: payload.relativePath?.trim() || 'Pictures/Shutterly',
    fileSizeBytes: Number.isFinite(payload.fileSizeBytes)
      ? Math.max(0, payload.fileSizeBytes)
      : 0,
    width: Number.isFinite(payload.width)
      ? Math.max(0, Math.trunc(payload.width))
      : 0,
    height: Number.isFinite(payload.height)
      ? Math.max(0, Math.trunc(payload.height))
      : 0,
    captureDurationMs: Number.isFinite(payload.captureDurationMs)
      ? Math.max(0, payload.captureDurationMs)
      : 0,
    capturedAtMs: Number.isFinite(payload.capturedAtMs)
      ? payload.capturedAtMs
      : 0,
    cameraId: normalizeLabel(payload.cameraId),
    lensFacing: normalizeLensFacing(payload.lensFacing),
    aspectRatio: normalizeAspectRatio(payload.aspectRatio),
    flashMode: normalizeFlashMode(payload.flashMode),
    ...(payload.mimeType ? { mimeType: payload.mimeType.trim() } : {}),
    ...(payload.captureFormat
      ? { captureFormat: normalizeStillCaptureFormat(payload.captureFormat) }
      : {}),
    ...(payload.captureGroupId ? { captureGroupId: payload.captureGroupId.trim() } : {}),
    ...(payload.rawMediaUri ? { rawMediaUri: payload.rawMediaUri } : {}),
    ...(payload.rawDisplayName
      ? { rawDisplayName: normalizeLabel(payload.rawDisplayName) }
      : {}),
    ...(payload.rawFileSizeBytes != null &&
    Number.isFinite(payload.rawFileSizeBytes)
      ? { rawFileSizeBytes: Math.max(0, payload.rawFileSizeBytes) }
      : {}),
    ...(payload.rawWidth != null && Number.isFinite(payload.rawWidth)
      ? { rawWidth: Math.max(0, Math.trunc(payload.rawWidth)) }
      : {}),
    ...(payload.rawHeight != null && Number.isFinite(payload.rawHeight)
      ? { rawHeight: Math.max(0, Math.trunc(payload.rawHeight)) }
      : {}),
    exif: {
      orientation: Number.isFinite(exif.orientation)
        ? Math.trunc(exif.orientation)
        : 1,
      rotationDegrees: Number.isFinite(exif.rotationDegrees)
        ? Math.trunc(exif.rotationDegrees)
        : 0,
      ...(exif.dateTimeOriginal
        ? { dateTimeOriginal: exif.dateTimeOriginal }
        : {}),
      ...(exif.focalLengthMm != null && Number.isFinite(exif.focalLengthMm)
        ? { focalLengthMm: exif.focalLengthMm }
        : {}),
      ...(exif.apertureFNumber != null &&
      Number.isFinite(exif.apertureFNumber)
        ? { apertureFNumber: exif.apertureFNumber }
        : {}),
      ...(exif.iso != null && Number.isFinite(exif.iso)
        ? { iso: Math.trunc(exif.iso) }
        : {}),
      ...(exif.exposureTimeSec != null &&
      Number.isFinite(exif.exposureTimeSec)
        ? { exposureTimeSec: exif.exposureTimeSec }
        : {}),
      ...(exif.make ? { make: exif.make } : {}),
      ...(exif.model ? { model: exif.model } : {}),
      ...(exif.lensModel ? { lensModel: exif.lensModel } : {}),
      ...(exif.software ? { software: exif.software } : {}),
    },
  };
}

export function normalizeCameraPreferences(
  payload: CameraPreferencesPayload,
): CameraPreferences {
  const trimmedId = payload.activeCameraId?.trim();
  return {
    ...(trimmedId && trimmedId.length > 0 ? { activeCameraId: trimmedId } : {}),
    lensFacing: normalizeLensFacing(payload.lensFacing),
    aspectRatio: normalizeAspectRatio(payload.aspectRatio),
    timerSeconds: normalizeTimerSeconds(payload.timerSeconds),
    flashMode: normalizeFlashMode(payload.flashMode),
    gridEnabled: Boolean(payload.gridEnabled),
    levelEnabled: Boolean(payload.levelEnabled),
  };
}

export function normalizeShutterEvent(
  payload: ShutterEventPayload,
): ShutterEvent {
  return {
    cameraId: normalizeLabel(payload.cameraId),
    lensFacing: normalizeLensFacing(payload.lensFacing),
    aspectRatio: normalizeAspectRatio(payload.aspectRatio),
    flashMode: normalizeFlashMode(payload.flashMode),
    timestampMs: Number.isFinite(payload.timestampMs) ? payload.timestampMs : 0,
  };
}

export function normalizeVideoRecordingStatus(
  payload: VideoRecordingStatusPayload,
): VideoRecordingStatus {
  return {
    state: normalizeVideoRecordingState(payload.state),
    ...(payload.cameraId ? { cameraId: normalizeLabel(payload.cameraId) } : {}),
    ...(payload.lensFacing
      ? { lensFacing: normalizeLensFacing(payload.lensFacing) }
      : {}),
    isRecording: Boolean(payload.isRecording),
    isPaused: Boolean(payload.isPaused),
    hasAudio: Boolean(payload.hasAudio),
    audioPermissionGranted: Boolean(payload.audioPermissionGranted),
    mutedFallback: Boolean(payload.mutedFallback),
    elapsedDurationMs: Number.isFinite(payload.elapsedDurationMs)
      ? Math.max(0, Math.trunc(payload.elapsedDurationMs))
      : 0,
    bytesWritten: Number.isFinite(payload.bytesWritten)
      ? Math.max(0, payload.bytesWritten)
      : 0,
    ...(payload.outputUri ? { outputUri: payload.outputUri } : {}),
    ...(payload.errorCode ? { errorCode: payload.errorCode.trim() } : {}),
    ...(payload.errorMessage ? { errorMessage: payload.errorMessage } : {}),
    ...(payload.activeAudioInputId
      ? { activeAudioInputId: payload.activeAudioInputId }
      : {}),
    ...(payload.activeAudioInputName
      ? { activeAudioInputName: payload.activeAudioInputName }
      : {}),
    ...(payload.activeAudioInputType
      ? { activeAudioInputType: payload.activeAudioInputType }
      : {}),
    ...(payload.audioFallbackToBuiltin != null
      ? { audioFallbackToBuiltin: Boolean(payload.audioFallbackToBuiltin) }
      : {}),
  };
}

export function normalizeVideoRecordingResult(
  payload: VideoRecordingResultPayload,
): VideoRecordingResult {
  return {
    mediaUri: payload.mediaUri,
    ...(payload.thumbnailUri ? { thumbnailUri: payload.thumbnailUri } : {}),
    thumbnailWidth: Number.isFinite(payload.thumbnailWidth)
      ? Math.max(0, Math.trunc(payload.thumbnailWidth))
      : 0,
    thumbnailHeight: Number.isFinite(payload.thumbnailHeight)
      ? Math.max(0, Math.trunc(payload.thumbnailHeight))
      : 0,
    displayName: normalizeLabel(payload.displayName),
    relativePath: payload.relativePath?.trim() || 'Movies/Shutterly',
    fileSizeBytes: Number.isFinite(payload.fileSizeBytes)
      ? Math.max(0, payload.fileSizeBytes)
      : 0,
    width: Number.isFinite(payload.width)
      ? Math.max(0, Math.trunc(payload.width))
      : 0,
    height: Number.isFinite(payload.height)
      ? Math.max(0, Math.trunc(payload.height))
      : 0,
    durationMs: Number.isFinite(payload.durationMs)
      ? Math.max(0, Math.trunc(payload.durationMs))
      : 0,
    hasAudio: Boolean(payload.hasAudio),
    audioPermissionGranted: Boolean(payload.audioPermissionGranted),
    mutedFallback: Boolean(payload.mutedFallback),
    recordedAtMs: Number.isFinite(payload.recordedAtMs)
      ? payload.recordedAtMs
      : 0,
    cameraId: normalizeLabel(payload.cameraId),
    lensFacing: normalizeLensFacing(payload.lensFacing),
    ...(payload.activeAudioInputId
      ? { activeAudioInputId: payload.activeAudioInputId }
      : {}),
    ...(payload.activeAudioInputName
      ? { activeAudioInputName: payload.activeAudioInputName }
      : {}),
    ...(payload.activeAudioInputType
      ? { activeAudioInputType: payload.activeAudioInputType }
      : {}),
    ...(payload.audioFallbackToBuiltin != null
      ? { audioFallbackToBuiltin: Boolean(payload.audioFallbackToBuiltin) }
      : {}),
  };
}

export function normalizeVideoRecordingEvent(
  payload: VideoRecordingEventPayload,
): VideoRecordingEvent {
  return {
    state: normalizeVideoRecordingState(payload.state),
    ...(payload.cameraId ? { cameraId: normalizeLabel(payload.cameraId) } : {}),
    ...(payload.lensFacing
      ? { lensFacing: normalizeLensFacing(payload.lensFacing) }
      : {}),
    isRecording: Boolean(payload.isRecording),
    isPaused: Boolean(payload.isPaused),
    hasAudio: Boolean(payload.hasAudio),
    audioPermissionGranted: Boolean(payload.audioPermissionGranted),
    mutedFallback: Boolean(payload.mutedFallback),
    elapsedDurationMs: Number.isFinite(payload.elapsedDurationMs)
      ? Math.max(0, Math.trunc(payload.elapsedDurationMs))
      : 0,
    bytesWritten: Number.isFinite(payload.bytesWritten)
      ? Math.max(0, payload.bytesWritten)
      : 0,
    ...(payload.outputUri ? { outputUri: payload.outputUri } : {}),
    ...(payload.thumbnailUri ? { thumbnailUri: payload.thumbnailUri } : {}),
    ...(payload.errorCode ? { errorCode: payload.errorCode.trim() } : {}),
    ...(payload.errorMessage ? { errorMessage: payload.errorMessage } : {}),
    timestampMs: Number.isFinite(payload.timestampMs) ? payload.timestampMs : 0,
    ...(payload.activeAudioInputId
      ? { activeAudioInputId: payload.activeAudioInputId }
      : {}),
    ...(payload.activeAudioInputName
      ? { activeAudioInputName: payload.activeAudioInputName }
      : {}),
    ...(payload.activeAudioInputType
      ? { activeAudioInputType: payload.activeAudioInputType }
      : {}),
    ...(payload.audioFallbackToBuiltin != null
      ? { audioFallbackToBuiltin: Boolean(payload.audioFallbackToBuiltin) }
      : {}),
  };
}

export function normalizeDeviceOrientationEvent(
  payload: DeviceOrientationEventPayload,
): DeviceOrientationEvent {
  return {
    rollDegrees: Number.isFinite(payload.rollDegrees) ? payload.rollDegrees : 0,
    levelOffsetDegrees: Number.isFinite(payload.levelOffsetDegrees)
      ? Math.max(-45, Math.min(45, payload.levelOffsetDegrees))
      : 0,
    orientationDegrees: normalizeQuarterTurn(payload.orientationDegrees),
    isFlat: Boolean(payload.isFlat),
    isLevel: Boolean(payload.isLevel),
    timestampMs: Number.isFinite(payload.timestampMs) ? payload.timestampMs : 0,
  };
}

export function normalizeProControlState(
  payload: ProControlStatePayload,
): ProControlState {
  return {
    ...(payload.cameraId ? { cameraId: normalizeLabel(payload.cameraId) } : {}),
    isoMode: normalizeProControlMode(payload.isoMode),
    ...(payload.manualIso != null && Number.isFinite(payload.manualIso)
      ? { manualIso: Math.trunc(payload.manualIso) }
      : {}),
    shutterMode: normalizeProControlMode(payload.shutterMode),
    ...(payload.manualShutterSpeedNs != null &&
    Number.isFinite(payload.manualShutterSpeedNs)
      ? { manualShutterSpeedNs: Math.trunc(payload.manualShutterSpeedNs) }
      : {}),
    focusMode: normalizeProControlMode(payload.focusMode),
    ...(payload.manualFocusDistanceDiopters != null &&
    Number.isFinite(payload.manualFocusDistanceDiopters)
      ? { manualFocusDistanceDiopters: payload.manualFocusDistanceDiopters }
      : {}),
    wbMode: normalizeWhiteBalanceMode(payload.wbMode),
    ...(payload.colorTemperatureKelvin != null &&
    Number.isFinite(payload.colorTemperatureKelvin)
      ? { colorTemperatureKelvin: Math.trunc(payload.colorTemperatureKelvin) }
      : {}),
    ...(payload.rggbGains ? { rggbGains: { ...payload.rggbGains } } : {}),
    afLocked: Boolean(payload.afLocked),
    aeLocked: Boolean(payload.aeLocked),
    isFixedFocus: Boolean(payload.isFixedFocus),
    isManualSensorSupported: Boolean(payload.isManualSensorSupported),
    isManualFocusSupported: Boolean(payload.isManualFocusSupported),
    isManualWhiteBalanceSupported: Boolean(
      payload.isManualWhiteBalanceSupported,
    ),
    isAfLockSupported: Boolean(payload.isAfLockSupported),
    isAeLockSupported: Boolean(payload.isAeLockSupported),
    ...(payload.activePhysicalCameraId
      ? { activePhysicalCameraId: normalizeLabel(payload.activePhysicalCameraId) }
      : {}),
  };
}

export function normalizeProTelemetryEvent(
  payload: ProTelemetryEventPayload,
): ProTelemetryEvent {
  return {
    cameraId: normalizeLabel(payload.cameraId),
    ...(payload.activePhysicalCameraId
      ? { activePhysicalCameraId: normalizeLabel(payload.activePhysicalCameraId) }
      : {}),
    ...(payload.activeFocalLengthMm != null &&
    Number.isFinite(payload.activeFocalLengthMm)
      ? { activeFocalLengthMm: payload.activeFocalLengthMm }
      : {}),
    ...(payload.activeApertureFNumber != null &&
    Number.isFinite(payload.activeApertureFNumber)
      ? { activeApertureFNumber: payload.activeApertureFNumber }
      : {}),
    ...(payload.iso != null && Number.isFinite(payload.iso)
      ? { iso: Math.trunc(payload.iso) }
      : {}),
    ...(payload.shutterSpeedNs != null &&
    Number.isFinite(payload.shutterSpeedNs)
      ? { shutterSpeedNs: Math.trunc(payload.shutterSpeedNs) }
      : {}),
    ...(payload.focusDistanceDiopters != null &&
    Number.isFinite(payload.focusDistanceDiopters)
      ? { focusDistanceDiopters: payload.focusDistanceDiopters }
      : {}),
    ...(payload.colorTemperature != null &&
    Number.isFinite(payload.colorTemperature)
      ? { colorTemperature: Math.trunc(payload.colorTemperature) }
      : {}),
    afLocked: Boolean(payload.afLocked),
    aeLocked: Boolean(payload.aeLocked),
    isoMode: normalizeProControlMode(payload.isoMode),
    shutterMode: normalizeProControlMode(payload.shutterMode),
    focusMode: normalizeProControlMode(payload.focusMode),
    wbMode: normalizeWhiteBalanceMode(payload.wbMode),
    isFixedFocus: Boolean(payload.isFixedFocus),
    ...(payload.afState ? { afState: payload.afState.trim() } : {}),
    ...(payload.aeState ? { aeState: payload.aeState.trim() } : {}),
    ...(payload.awbState ? { awbState: payload.awbState.trim() } : {}),
    timestampMs: Number.isFinite(payload.timestampMs) ? payload.timestampMs : 0,
  };
}

function normalizeProControlMode(value: string | undefined): ProControlMode {
  return value?.trim().toUpperCase() === 'MANUAL' ? 'MANUAL' : 'AUTO';
}

function normalizeWhiteBalanceMode(
  value: string | undefined,
): CameraWhiteBalanceMode {
  const upper = value?.trim().toUpperCase();
  switch (upper) {
    case 'INCANDESCENT':
    case 'FLUORESCENT':
    case 'WARM_FLUORESCENT':
    case 'DAYLIGHT':
    case 'CLOUDY_DAYLIGHT':
    case 'TWILIGHT':
    case 'SHADE':
    case 'MANUAL':
    case 'AUTO':
      return upper;
    default:
      return 'AUTO';
  }
}

function normalizeQuarterTurn(value: number | undefined): DeviceOrientationQuarterTurn {
  if (value == null || !Number.isFinite(value)) {
    return 0;
  }
  const wrapped = ((Math.round(value) % 360) + 360) % 360;
  if (wrapped >= 45 && wrapped < 135) {
    return 90;
  }
  if (wrapped >= 135 && wrapped < 225) {
    return 180;
  }
  if (wrapped >= 225 && wrapped < 315) {
    return 270;
  }
  return 0;
}

function normalizeVideoRecordingState(
  value: string | undefined,
): CameraVideoRecordingState {
  const upper = value?.trim().toUpperCase();
  switch (upper) {
    case 'IDLE':
    case 'STARTING':
    case 'RECORDING':
    case 'PAUSED':
    case 'FINALIZING':
    case 'FINALIZED':
    case 'ERROR':
      return upper;
    default:
      return 'IDLE';
  }
}

function normalizeLensFacing(value: string | undefined): CameraLensFacing {
  return value?.trim().toUpperCase() === 'FRONT' ? 'FRONT' : 'BACK';
}

function normalizeAspectRatio(value: string | undefined): CameraAspectRatio {
  switch (value?.trim().toLowerCase()) {
    case '16:9':
      return '16:9';
    case '1:1':
      return '1:1';
    case 'full':
      return 'full';
    default:
      return '4:3';
  }
}

function normalizeTimerSeconds(
  value: number | undefined,
): CameraTimerSeconds {
  const rounded =
    value != null && Number.isFinite(value) ? Math.trunc(value) : 0;
  return rounded === 3 || rounded === 10 ? rounded : 0;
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
      ? device.streamCapabilities.map(stream => ({
          ...stream,
          resolutions: Array.isArray(stream.resolutions)
            ? stream.resolutions
            : stream.sampleResolutions,
        }))
      : [],
    maxResolutionStreamCapabilities: Array.isArray(
      device.maxResolutionStreamCapabilities,
    )
      ? device.maxResolutionStreamCapabilities
      : [],
    manualSensor: {
      ...device.manualSensor,
      ...(Array.isArray(device.manualSensor.colorCorrectionModes)
        ? { colorCorrectionModes: device.manualSensor.colorCorrectionModes }
        : {}),
      ...(Array.isArray(device.manualSensor.aeTargetFpsRanges)
        ? { aeTargetFpsRanges: device.manualSensor.aeTargetFpsRanges }
        : {}),
    },
    cameraXExtensions: Array.isArray(device.cameraXExtensions)
      ? device.cameraXExtensions
      : [],
    ...(device.oisSupportedPhysicalCameraIds
      ? { oisSupportedPhysicalCameraIds: device.oisSupportedPhysicalCameraIds }
      : {}),
    ...(device.supportedStillFormats
      ? { supportedStillFormats: device.supportedStillFormats }
      : {}),
    ...(device.supportsHeif != null
      ? { supportsHeif: Boolean(device.supportsHeif) }
      : {}),
  };
}

export function normalizeStillCaptureConfig(
  payload: StillCaptureConfigPayload,
): StillCaptureConfig {
  return {
    format: normalizeStillCaptureFormat(payload.format),
    proPhotoMode: Boolean(payload.proPhotoMode),
    fullResolution: Boolean(payload.fullResolution),
    ...(payload.targetResolution
      ? { targetResolution: normalizeSize(payload.targetResolution) }
      : {}),
    aspectRatio: normalizeAspectRatio(payload.aspectRatio),
    requiresFullResStillBinding: Boolean(payload.requiresFullResStillBinding),
  };
}

export function normalizeBurstCaptureStatus(
  payload: BurstCaptureStatusPayload,
): BurstCaptureStatus {
  return {
    ...(payload.burstId ? { burstId: payload.burstId } : {}),
    state: normalizeBurstCaptureState(payload.state),
    ...(payload.cameraId ? { cameraId: normalizeLabel(payload.cameraId) } : {}),
    ...(payload.lensFacing
      ? { lensFacing: normalizeLensFacing(payload.lensFacing) }
      : {}),
    captureFormat: normalizeStillCaptureFormat(payload.captureFormat),
    isActive: Boolean(payload.isActive),
    framesCaptured: Number.isFinite(payload.framesCaptured)
      ? Math.max(0, Math.trunc(payload.framesCaptured))
      : 0,
    framesSaved: Number.isFinite(payload.framesSaved)
      ? Math.max(0, Math.trunc(payload.framesSaved))
      : 0,
    failedFrames: Number.isFinite(payload.failedFrames)
      ? Math.max(0, Math.trunc(payload.failedFrames))
      : 0,
    inFlightCaptures: Number.isFinite(payload.inFlightCaptures)
      ? Math.max(0, Math.trunc(payload.inFlightCaptures))
      : 0,
    inFlightSaves: Number.isFinite(payload.inFlightSaves)
      ? Math.max(0, Math.trunc(payload.inFlightSaves))
      : 0,
    maxFrames: Number.isFinite(payload.maxFrames)
      ? Math.max(1, Math.trunc(payload.maxFrames))
      : 20,
    ...(payload.latestMediaUri ? { latestMediaUri: payload.latestMediaUri } : {}),
    ...(payload.latestThumbnailUri
      ? { latestThumbnailUri: payload.latestThumbnailUri }
      : {}),
    ...(payload.errorMessage ? { errorMessage: payload.errorMessage } : {}),
  };
}

export function normalizeBurstCaptureEvent(
  payload: BurstCaptureEventPayload,
): BurstCaptureEvent {
  return {
    burstId: payload.burstId,
    state: normalizeBurstCaptureState(payload.state),
    cameraId: normalizeLabel(payload.cameraId),
    lensFacing: normalizeLensFacing(payload.lensFacing),
    captureFormat: normalizeStillCaptureFormat(payload.captureFormat),
    isActive: Boolean(payload.isActive),
    framesCaptured: Number.isFinite(payload.framesCaptured)
      ? Math.max(0, Math.trunc(payload.framesCaptured))
      : 0,
    framesSaved: Number.isFinite(payload.framesSaved)
      ? Math.max(0, Math.trunc(payload.framesSaved))
      : 0,
    failedFrames: Number.isFinite(payload.failedFrames)
      ? Math.max(0, Math.trunc(payload.failedFrames))
      : 0,
    inFlightCaptures: Number.isFinite(payload.inFlightCaptures)
      ? Math.max(0, Math.trunc(payload.inFlightCaptures))
      : 0,
    inFlightSaves: Number.isFinite(payload.inFlightSaves)
      ? Math.max(0, Math.trunc(payload.inFlightSaves))
      : 0,
    maxFrames: Number.isFinite(payload.maxFrames)
      ? Math.max(1, Math.trunc(payload.maxFrames))
      : 20,
    ...(payload.latestMediaUri ? { latestMediaUri: payload.latestMediaUri } : {}),
    ...(payload.latestThumbnailUri
      ? { latestThumbnailUri: payload.latestThumbnailUri }
      : {}),
    ...(payload.errorMessage ? { errorMessage: payload.errorMessage } : {}),
    timestampMs: Number.isFinite(payload.timestampMs) ? payload.timestampMs : 0,
  };
}

export function normalizeBurstCaptureResult(
  payload: BurstCaptureResultPayload,
): BurstCaptureResult {
  return {
    burstId: payload.burstId,
    state: normalizeBurstCaptureState(payload.state),
    cameraId: normalizeLabel(payload.cameraId),
    lensFacing: normalizeLensFacing(payload.lensFacing),
    captureFormat: normalizeStillCaptureFormat(payload.captureFormat),
    framesRequested: Number.isFinite(payload.framesRequested)
      ? Math.max(0, Math.trunc(payload.framesRequested))
      : 0,
    framesCaptured: Number.isFinite(payload.framesCaptured)
      ? Math.max(0, Math.trunc(payload.framesCaptured))
      : 0,
    framesSaved: Number.isFinite(payload.framesSaved)
      ? Math.max(0, Math.trunc(payload.framesSaved))
      : 0,
    failedFrames: Number.isFinite(payload.failedFrames)
      ? Math.max(0, Math.trunc(payload.failedFrames))
      : 0,
    durationMs: Number.isFinite(payload.durationMs)
      ? Math.max(0, payload.durationMs)
      : 0,
    items: Array.isArray(payload.items)
      ? payload.items.map(normalizePhotoCaptureResult)
      : [],
  };
}

function normalizeSize(size: CameraSize): CameraSizePayload {
  const width = Number.isFinite(size.width) ? Math.max(1, Math.round(size.width)) : 1;
  const height = Number.isFinite(size.height) ? Math.max(1, Math.round(size.height)) : 1;
  const megapixels = Number.isFinite(size.megapixels)
    ? size.megapixels
    : Math.round(((width * height) / 1_000_000) * 100) / 100;
  return { width, height, megapixels };
}

function normalizeStillCaptureFormat(
  value: string | undefined,
): StillCaptureFormat {
  const upper = value?.trim().toUpperCase();
  switch (upper) {
    case 'RAW':
    case 'DNG':
      return 'RAW';
    case 'JPEG_RAW':
    case 'RAW_JPEG':
    case 'JPEG+RAW':
      return 'JPEG_RAW';
    case 'HEIF':
    case 'HEIC':
      return 'HEIF';
    default:
      return 'JPEG';
  }
}

function normalizeBurstCaptureState(
  value: string | undefined,
): BurstCaptureState {
  const upper = value?.trim().toUpperCase();
  switch (upper) {
    case 'STARTING':
    case 'CAPTURING':
    case 'FINISHING':
    case 'COMPLETED':
    case 'CANCELLED':
    case 'ERROR':
      return upper;
    default:
      return 'IDLE';
  }
}

function normalizeLabel(value: string | undefined): string {
  const trimmed = value?.trim();
  return trimmed && trimmed.length > 0 ? trimmed : 'unknown';
}

function normalizeFocusPeakingColor(
  value: string | undefined,
): FocusPeakingColor {
  const upper = value?.trim().toUpperCase();
  switch (upper) {
    case 'GREEN':
    case 'BLUE':
    case 'YELLOW':
    case 'CYAN':
    case 'WHITE':
      return upper;
    default:
      return 'RED';
  }
}

function normalizeHistogramBinArray(
  bins: ReadonlyArray<number> | undefined,
): ReadonlyArray<number> {
  if (!Array.isArray(bins)) {
    return Array.from({ length: 64 }, () => 0);
  }
  return Array.from({ length: 64 }, (_, index) => {
    const raw = bins[index];
    if (typeof raw !== 'number' || !Number.isFinite(raw)) {
      return 0;
    }
    return Math.min(1, Math.max(0, raw));
  });
}

export function normalizeMonitoringStatus(
  payload: MonitoringStatusPayload,
): MonitoringStatus {
  const isFixedFocus = Boolean(payload.isFixedFocus);
  const focusPeakingEnabled = Boolean(payload.focusPeakingEnabled);
  return {
    histogramEnabled: Boolean(payload.histogramEnabled),
    rgbHistogramEnabled: Boolean(payload.rgbHistogramEnabled),
    focusPeakingEnabled,
    focusPeakingActive:
      payload.focusPeakingActive != null
        ? Boolean(payload.focusPeakingActive) && !isFixedFocus
        : focusPeakingEnabled && !isFixedFocus,
    focusPeakingColor: normalizeFocusPeakingColor(payload.focusPeakingColor),
    focusPeakingSensitivity: clampFocusPeakingSensitivity(
      payload.focusPeakingSensitivity,
    ),
    zebraEnabled: Boolean(payload.zebraEnabled),
    zebraThreshold: clampZebraThreshold(payload.zebraThreshold),
    isAnalyzerAttached: Boolean(payload.isAnalyzerAttached),
    isFixedFocus,
  };
}

export function normalizeHistogramUpdatedEvent(
  payload: HistogramUpdatedEventPayload,
): HistogramUpdatedEvent {
  return {
    cameraId: normalizeLabel(payload.cameraId),
    bins: normalizeHistogramBinArray(payload.bins),
    ...(Array.isArray(payload.redBins)
      ? { redBins: normalizeHistogramBinArray(payload.redBins) }
      : {}),
    ...(Array.isArray(payload.greenBins)
      ? { greenBins: normalizeHistogramBinArray(payload.greenBins) }
      : {}),
    ...(Array.isArray(payload.blueBins)
      ? { blueBins: normalizeHistogramBinArray(payload.blueBins) }
      : {}),
    meanLuminance: Number.isFinite(payload.meanLuminance)
      ? Math.min(1, Math.max(0, payload.meanLuminance))
      : 0,
    shadowClippingRatio: Number.isFinite(payload.shadowClippingRatio)
      ? Math.min(1, Math.max(0, payload.shadowClippingRatio))
      : 0,
    highlightClippingRatio: Number.isFinite(payload.highlightClippingRatio)
      ? Math.min(1, Math.max(0, payload.highlightClippingRatio))
      : 0,
    sampleCount: Number.isFinite(payload.sampleCount)
      ? Math.max(0, Math.trunc(payload.sampleCount))
      : 0,
    timestampMs: Number.isFinite(payload.timestampMs) ? payload.timestampMs : 0,
  };
}

function normalizeVideoResolution(
  value: string | undefined,
): VideoResolutionPreset {
  const upper = value?.trim().toUpperCase();
  switch (upper) {
    case '720P':
    case 'HD':
      return '720P';
    case '1080P':
    case 'FHD':
      return '1080P';
    case '8K':
      return '8K';
    default:
      return '4K';
  }
}

function normalizeVideoFps(value: number | undefined): VideoFrameRateOption {
  if (value === 24 || value === 60) {
    return value;
  }
  return 30;
}

function normalizeVideoStabilizationMode(
  value: string | undefined,
): VideoStabilizationMode {
  const upper = value?.trim().toUpperCase();
  switch (upper) {
    case 'OFF':
    case 'OIS':
    case 'OIS_EIS':
      return upper;
    default:
      return 'EIS';
  }
}

function normalizeVideoCodec(value: string | undefined): VideoCodec {
  return value?.trim().toUpperCase() === 'HEVC' ? 'HEVC' : 'H264';
}

function normalizeVideoBitrateTier(
  value: string | undefined,
): VideoBitrateTier {
  const upper = value?.trim().toUpperCase();
  switch (upper) {
    case 'LOW':
    case 'HIGH':
    case 'PRO':
      return upper;
    default:
      return 'STANDARD';
  }
}

function normalizeVideoHdrMode(value: string | undefined): VideoHdrMode {
  const upper = value?.trim().toUpperCase();
  switch (upper) {
    case 'HLG10':
    case 'HDR10':
      return upper;
    default:
      return 'SDR';
  }
}

function normalizeAudioInputType(value: string | undefined): AudioInputType {
  const upper = value?.trim().toUpperCase();
  switch (upper) {
    case 'AUTO':
    case 'WIRED':
    case 'USB':
    case 'BLUETOOTH':
      return upper;
    default:
      return 'BUILTIN';
  }
}

export function normalizeVideoConfig(payload: VideoConfigPayload): VideoConfig {
  return {
    ...(payload.cameraId ? { cameraId: normalizeLabel(payload.cameraId) } : {}),
    resolution: normalizeVideoResolution(payload.resolution),
    fps: normalizeVideoFps(payload.fps),
    stabilizationMode: normalizeVideoStabilizationMode(
      payload.stabilizationMode,
    ),
    codec: normalizeVideoCodec(payload.codec),
    bitrateTier: normalizeVideoBitrateTier(payload.bitrateTier),
    targetBitrateBps: Number.isFinite(payload.targetBitrateBps)
      ? Math.max(1, Math.trunc(payload.targetBitrateBps))
      : 45_000_000,
    hdrMode: normalizeVideoHdrMode(payload.hdrMode),
    audioInputId: payload.audioInputId?.trim() || 'auto',
    supportedResolutions: Array.isArray(payload.supportedResolutions)
      ? payload.supportedResolutions.map(normalizeVideoResolution)
      : ['720P', '1080P', '4K'],
    supportedFrameRates: Array.isArray(payload.supportedFrameRates)
      ? payload.supportedFrameRates.map(normalizeVideoFps)
      : [24, 30],
    supportedStabilizationModes: Array.isArray(
      payload.supportedStabilizationModes,
    )
      ? payload.supportedStabilizationModes.map(normalizeVideoStabilizationMode)
      : ['OFF', 'EIS'],
    supportedCodecs: Array.isArray(payload.supportedCodecs)
      ? payload.supportedCodecs.map(normalizeVideoCodec)
      : ['H264', 'HEVC'],
    supportedHdrModes: Array.isArray(payload.supportedHdrModes)
      ? payload.supportedHdrModes.map(normalizeVideoHdrMode)
      : ['SDR'],
  };
}

export function normalizeAudioInputsSnapshot(
  payload: AudioInputsSnapshotPayload,
): AudioInputsSnapshot {
  return {
    devices: Array.isArray(payload.devices)
      ? payload.devices.map(device => ({
          id: device.id,
          ...(device.deviceId != null ? { deviceId: device.deviceId } : {}),
          name: device.name?.trim() || 'Microphone',
          type: normalizeAudioInputType(device.type),
          isExternal: Boolean(device.isExternal),
          isDefault: Boolean(device.isDefault),
          sampleRates: Array.isArray(device.sampleRates)
            ? device.sampleRates
            : [],
          channelCounts: Array.isArray(device.channelCounts)
            ? device.channelCounts
            : [],
        }))
      : [],
    selectedInputId: payload.selectedInputId?.trim() || 'auto',
    activeInputId: payload.activeInputId?.trim() || 'builtin',
    activeInputType: normalizeAudioInputType(payload.activeInputType),
    activeInputName: payload.activeInputName?.trim() || 'Built-in Mic',
    hasExternalMic: Boolean(payload.hasExternalMic),
    fallbackToBuiltin: Boolean(payload.fallbackToBuiltin),
    timestampMs: Number.isFinite(payload.timestampMs) ? payload.timestampMs : 0,
  };
}

export function normalizeProShootingPreset(
  payload: ProShootingPresetPayload,
): ProShootingPreset {
  return {
    id: payload.id,
    name: payload.name?.trim() || 'Preset',
    createdAtMs: Number.isFinite(payload.createdAtMs) ? payload.createdAtMs : 0,
    updatedAtMs: Number.isFinite(payload.updatedAtMs) ? payload.updatedAtMs : 0,
    cameraSettings: {
      ...(payload.cameraSettings?.cameraId
        ? { cameraId: normalizeLabel(payload.cameraSettings.cameraId) }
        : {}),
      lensFacing: normalizeLensFacing(payload.cameraSettings?.lensFacing),
      ...(payload.cameraSettings?.zoomRatio != null &&
      Number.isFinite(payload.cameraSettings.zoomRatio)
        ? { zoomRatio: payload.cameraSettings.zoomRatio }
        : {}),
      aspectRatio: normalizeAspectRatio(payload.cameraSettings?.aspectRatio),
      captureFormat: normalizeStillCaptureFormat(
        payload.cameraSettings?.captureFormat,
      ),
      proPhotoMode: Boolean(payload.cameraSettings?.proPhotoMode),
      fullResolution: Boolean(payload.cameraSettings?.fullResolution),
      isoMode: normalizeProControlMode(payload.cameraSettings?.isoMode),
      ...(payload.cameraSettings?.manualIso != null
        ? { manualIso: Math.trunc(payload.cameraSettings.manualIso) }
        : {}),
      shutterMode: normalizeProControlMode(
        payload.cameraSettings?.shutterMode,
      ),
      ...(payload.cameraSettings?.manualShutterSpeedNs != null
        ? {
            manualShutterSpeedNs: Math.trunc(
              payload.cameraSettings.manualShutterSpeedNs,
            ),
          }
        : {}),
      focusMode: normalizeProControlMode(payload.cameraSettings?.focusMode),
      ...(payload.cameraSettings?.manualFocusDistanceDiopters != null
        ? {
            manualFocusDistanceDiopters:
              payload.cameraSettings.manualFocusDistanceDiopters,
          }
        : {}),
      wbMode: normalizeWhiteBalanceMode(payload.cameraSettings?.wbMode),
      ...(payload.cameraSettings?.colorTemperatureKelvin != null
        ? {
            colorTemperatureKelvin: Math.trunc(
              payload.cameraSettings.colorTemperatureKelvin,
            ),
          }
        : {}),
      exposureCompensationIndex: Number.isFinite(
        payload.cameraSettings?.exposureCompensationIndex,
      )
        ? Math.trunc(payload.cameraSettings.exposureCompensationIndex)
        : 0,
    },
    videoSettings: {
      resolution: normalizeVideoResolution(payload.videoSettings?.resolution),
      fps: normalizeVideoFps(payload.videoSettings?.fps),
      stabilizationMode: normalizeVideoStabilizationMode(
        payload.videoSettings?.stabilizationMode,
      ),
      codec: normalizeVideoCodec(payload.videoSettings?.codec),
      bitrateTier: normalizeVideoBitrateTier(
        payload.videoSettings?.bitrateTier,
      ),
      hdrMode: normalizeVideoHdrMode(payload.videoSettings?.hdrMode),
      audioInputId: payload.videoSettings?.audioInputId?.trim() || 'auto',
    },
  };
}
