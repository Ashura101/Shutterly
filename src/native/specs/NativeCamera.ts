import type { CodegenTypes, TurboModule } from 'react-native';
import { TurboModuleRegistry } from 'react-native';

export type CameraSizePayload = {
  width: number;
  height: number;
  megapixels: number;
};

export type CameraIntRangePayload = {
  min: number;
  max: number;
};

export type CameraLongRangePayload = {
  min: number;
  max: number;
};

export type CameraFloatRangePayload = {
  min: number;
  max: number;
};

export type CameraStreamCapabilityPayload = {
  formatCode: number;
  formatName: string;
  outputCount: number;
  maxResolution?: CameraSizePayload;
  minResolution?: CameraSizePayload;
  highResolutionCount: number;
  maxHighResolution?: CameraSizePayload;
  sampleResolutions: ReadonlyArray<CameraSizePayload>;
  resolutions?: ReadonlyArray<CameraSizePayload>;
};

export type CameraManualSensorPayload = {
  isoRange?: CameraIntRangePayload;
  exposureTimeRangeNs?: CameraLongRangePayload;
  maxAnalogSensitivity?: number;
  focusDistanceCalibration: string;
  minimumFocusDistanceDiopters?: number;
  hyperfocalDistanceDiopters?: number;
  exposureCompensationRange?: CameraIntRangePayload;
  exposureCompensationStep?: number;
  zoomRatioRange?: CameraFloatRangePayload;
  aeModes: ReadonlyArray<string>;
  afModes: ReadonlyArray<string>;
  awbModes: ReadonlyArray<string>;
  opticalStabilizationModes: ReadonlyArray<string>;
  videoStabilizationModes: ReadonlyArray<string>;
  colorCorrectionModes?: ReadonlyArray<string>;
  colorTemperatureRange?: CameraIntRangePayload;
  aeLockAvailable?: boolean;
  awbLockAvailable?: boolean;
  aeTargetFpsRanges?: ReadonlyArray<CameraIntRangePayload>;
  supportsManualWhiteBalance?: boolean;
  supportsColorTemperature?: boolean;
};

export type VideoCapabilitiesSummaryPayload = {
  supportedQualities: ReadonlyArray<string>;
  supportedResolutions: ReadonlyArray<CameraSizePayload>;
  aeTargetFpsRanges: ReadonlyArray<CameraIntRangePayload>;
  supportedFrameRates: ReadonlyArray<number>;
  highSpeedFpsRanges: ReadonlyArray<CameraIntRangePayload>;
  stabilizationModes: ReadonlyArray<string>;
  supportsVideoStabilization: boolean;
  supportsOpticalStabilization: boolean;
  supportedCodecs: ReadonlyArray<string>;
  supportedDynamicRangeProfiles: ReadonlyArray<string>;
  supportsTenBitHdr: boolean;
  recommendedTenBitProfile?: string;
};

export type CameraExtensionStatusPayload = {
  mode: string;
  modeCode: number;
  supported: boolean;
};

export type CameraDeviceCapabilityPayload = {
  cameraId: string;
  listedInCameraIdList: boolean;
  isPhysicalOnly: boolean;
  parentLogicalIds: ReadonlyArray<string>;
  lensFacing: string;
  hardwareLevel: string;
  isLogicalMultiCamera: boolean;
  physicalCameraIds: ReadonlyArray<string>;
  sensorOrientation: number;
  focalLengthsMm: ReadonlyArray<number>;
  aperturesFNumber: ReadonlyArray<number>;
  sensorPhysicalSizeMm?: ReadonlyArray<number>;
  pixelArraySize?: CameraSizePayload;
  activeArraySize?: CameraSizePayload;
  capabilities: ReadonlyArray<string>;
  supportsRaw: boolean;
  supportsManualSensor: boolean;
  supportsManualPostProcessing: boolean;
  supportsReadSensorSettings: boolean;
  supportsBurstCapture: boolean;
  supportsTenBitDynamicRange: boolean;
  supportsUltraHighResolution: boolean;
  streamCapabilities: ReadonlyArray<CameraStreamCapabilityPayload>;
  maxResolutionStreamCapabilities: ReadonlyArray<CameraStreamCapabilityPayload>;
  manualSensor: CameraManualSensorPayload;
  cameraXExtensions: ReadonlyArray<CameraExtensionStatusPayload>;
  inspectionError?: string;
  hasFlashUnit?: boolean;
  supportsOpticalStabilization?: boolean;
  oisSupportedPhysicalCameraIds?: ReadonlyArray<string>;
  supportedStillFormats?: ReadonlyArray<string>;
  supportsHeif?: boolean;
  videoCapabilities?: VideoCapabilitiesSummaryPayload;
};

export type CameraCapabilityMatrixPayload = {
  generatedAtMs: number;
  deviceManufacturer: string;
  deviceModel: string;
  sdkInt: number;
  logicalCameraIdCount: number;
  totalEnumeratedCameraCount: number;
  cameraXAvailable: boolean;
  cameraXExtensionsAvailable: boolean;
  cameraXError?: string;
  cameras: ReadonlyArray<CameraDeviceCapabilityPayload>;
};

export type CameraPreviewStatusPayload = {
  isPreviewActive: boolean;
  activeCameraId?: string;
  lensFacing?: string;
  hasAttachedSurface: boolean;
  hasBoundImageCapture: boolean;
  hasBoundVideoCapture?: boolean;
  hasBoundImageAnalysis?: boolean;
  sessionState?: string;
  activeCaptureFormat?: string;
  isFullResStillMode?: boolean;
};

export type SmokeCaptureResultPayload = {
  filePath: string;
  fileSizeBytes: number;
  width: number;
  height: number;
  captureDurationMs: number;
  cameraId: string;
};

export type CameraZoomStatePayload = {
  cameraId: string;
  zoomRatio: number;
  linearZoom: number;
  minZoomRatio: number;
  maxZoomRatio: number;
  isFixedFocus: boolean;
};

export type CameraFocusStatePayload = {
  cameraId: string;
  state: string;
  normalizedX?: number;
  normalizedY?: number;
  isFixedFocus: boolean;
  isFocusSuccessful?: boolean;
  aeMetered: boolean;
};

export type CameraExposureStatePayload = {
  cameraId: string;
  exposureCompensationIndex: number;
  minIndex: number;
  maxIndex: number;
  stepEv: number;
  exposureCompensationEv: number;
  isSupported: boolean;
};

export type CameraFlashStatePayload = {
  cameraId: string;
  requestedMode: string;
  activeMode: string;
  hasFlashUnit: boolean;
  isTorchEnabled: boolean;
};

export type CameraStateChangedEventPayload = {
  sessionState: string;
  isPreviewActive: boolean;
  activeCameraId?: string;
  lensFacing?: string;
  hasAttachedSurface: boolean;
  hasBoundImageCapture: boolean;
  hasBoundVideoCapture?: boolean;
  hasBoundImageAnalysis?: boolean;
  activeCaptureFormat?: string;
  isFullResStillMode?: boolean;
  errorCode?: string;
  errorMessage?: string;
  recoverable?: boolean;
  recoveryAttempt?: number;
  timestampMs: number;
};

export type FocusStateChangedEventPayload = {
  cameraId?: string;
  state: string;
  normalizedX?: number;
  normalizedY?: number;
  isFixedFocus: boolean;
  isFocusSuccessful?: boolean;
  aeMetered: boolean;
  timestampMs: number;
};

export type ZoomChangedEventPayload = {
  cameraId: string;
  zoomRatio: number;
  linearZoom: number;
  minZoomRatio: number;
  maxZoomRatio: number;
  isFixedFocus: boolean;
  timestampMs: number;
};

export type CapturePhotoOptionsPayload = {
  aspectRatio?: string;
  flashMode?: string;
  rotationDegrees?: number;
  format?: string;
  targetResolution?: CameraSizePayload;
};

export type PreservedExifMetadataPayload = {
  orientation: number;
  rotationDegrees: number;
  dateTimeOriginal?: string;
  focalLengthMm?: number;
  apertureFNumber?: number;
  iso?: number;
  exposureTimeSec?: number;
  make?: string;
  model?: string;
  lensModel?: string;
  software?: string;
};

export type PhotoCaptureResultPayload = {
  mediaUri: string;
  thumbnailUri?: string;
  thumbnailWidth: number;
  thumbnailHeight: number;
  displayName: string;
  relativePath: string;
  fileSizeBytes: number;
  width: number;
  height: number;
  captureDurationMs: number;
  capturedAtMs: number;
  cameraId: string;
  lensFacing: string;
  aspectRatio: string;
  flashMode: string;
  exif: PreservedExifMetadataPayload;
  mimeType?: string;
  captureFormat?: string;
  captureGroupId?: string;
  rawMediaUri?: string;
  rawDisplayName?: string;
  rawFileSizeBytes?: number;
  rawWidth?: number;
  rawHeight?: number;
};

export type StillCaptureConfigPayload = {
  format: string;
  proPhotoMode: boolean;
  fullResolution: boolean;
  targetResolution?: CameraSizePayload;
  aspectRatio: string;
  requiresFullResStillBinding: boolean;
};

export type StillCaptureConfigPatchPayload = {
  format?: string;
  proPhotoMode?: boolean;
  fullResolution?: boolean;
  targetResolution?: CameraSizePayload;
  clearTargetResolution?: boolean;
  aspectRatio?: string;
};

export type BurstCaptureOptionsPayload = {
  aspectRatio?: string;
  flashMode?: string;
  rotationDegrees?: number;
  maxFrames?: number;
  format?: string;
  targetResolution?: CameraSizePayload;
};

export type BurstCaptureStatusPayload = {
  burstId?: string;
  state: string;
  cameraId?: string;
  lensFacing?: string;
  captureFormat: string;
  isActive: boolean;
  framesCaptured: number;
  framesSaved: number;
  failedFrames: number;
  inFlightCaptures: number;
  inFlightSaves: number;
  maxFrames: number;
  latestMediaUri?: string;
  latestThumbnailUri?: string;
  errorMessage?: string;
};

export type BurstCaptureEventPayload = {
  burstId: string;
  state: string;
  cameraId: string;
  lensFacing: string;
  captureFormat: string;
  isActive: boolean;
  framesCaptured: number;
  framesSaved: number;
  failedFrames: number;
  inFlightCaptures: number;
  inFlightSaves: number;
  maxFrames: number;
  latestMediaUri?: string;
  latestThumbnailUri?: string;
  errorMessage?: string;
  timestampMs: number;
};

export type BurstCaptureResultPayload = {
  burstId: string;
  state: string;
  cameraId: string;
  lensFacing: string;
  captureFormat: string;
  framesRequested: number;
  framesCaptured: number;
  framesSaved: number;
  failedFrames: number;
  durationMs: number;
  items: ReadonlyArray<PhotoCaptureResultPayload>;
};

export type CameraPreferencesPayload = {
  activeCameraId?: string;
  lensFacing: string;
  aspectRatio: string;
  timerSeconds: number;
  flashMode: string;
  gridEnabled: boolean;
  levelEnabled: boolean;
};

export type CameraPreferencesPatchPayload = {
  activeCameraId?: string;
  clearActiveCameraId?: boolean;
  lensFacing?: string;
  aspectRatio?: string;
  timerSeconds?: number;
  flashMode?: string;
  gridEnabled?: boolean;
  levelEnabled?: boolean;
};

export type ShutterEventPayload = {
  cameraId: string;
  lensFacing: string;
  aspectRatio: string;
  flashMode: string;
  timestampMs: number;
};

export type StartVideoRecordingOptionsPayload = {
  enableAudio?: boolean;
  rotationDegrees?: number;
  audioInputId?: string;
};

export type VideoRecordingStatusPayload = {
  state: string;
  cameraId?: string;
  lensFacing?: string;
  isRecording: boolean;
  isPaused: boolean;
  hasAudio: boolean;
  audioPermissionGranted: boolean;
  mutedFallback: boolean;
  elapsedDurationMs: number;
  bytesWritten: number;
  outputUri?: string;
  errorCode?: string;
  errorMessage?: string;
  activeAudioInputId?: string;
  activeAudioInputName?: string;
  activeAudioInputType?: string;
  audioFallbackToBuiltin?: boolean;
};

export type VideoRecordingResultPayload = {
  mediaUri: string;
  thumbnailUri?: string;
  thumbnailWidth: number;
  thumbnailHeight: number;
  displayName: string;
  relativePath: string;
  fileSizeBytes: number;
  width: number;
  height: number;
  durationMs: number;
  hasAudio: boolean;
  audioPermissionGranted: boolean;
  mutedFallback: boolean;
  recordedAtMs: number;
  cameraId: string;
  lensFacing: string;
  activeAudioInputId?: string;
  activeAudioInputName?: string;
  activeAudioInputType?: string;
  audioFallbackToBuiltin?: boolean;
};

export type VideoRecordingEventPayload = {
  state: string;
  cameraId?: string;
  lensFacing?: string;
  isRecording: boolean;
  isPaused: boolean;
  hasAudio: boolean;
  audioPermissionGranted: boolean;
  mutedFallback: boolean;
  elapsedDurationMs: number;
  bytesWritten: number;
  outputUri?: string;
  thumbnailUri?: string;
  errorCode?: string;
  errorMessage?: string;
  timestampMs: number;
  activeAudioInputId?: string;
  activeAudioInputName?: string;
  activeAudioInputType?: string;
  audioFallbackToBuiltin?: boolean;
};

export type DeviceOrientationEventPayload = {
  rollDegrees: number;
  levelOffsetDegrees: number;
  orientationDegrees: number;
  isFlat: boolean;
  isLevel: boolean;
  timestampMs: number;
};

export type RggbGainsPayload = {
  red: number;
  greenEven: number;
  greenOdd: number;
  blue: number;
};

export type ProControlsPatchPayload = {
  isoMode?: string;
  manualIso?: number;
  shutterMode?: string;
  manualShutterSpeedNs?: number;
  focusMode?: string;
  manualFocusDistanceDiopters?: number;
  wbMode?: string;
  colorTemperatureKelvin?: number;
  rggbGains?: RggbGainsPayload;
  afLocked?: boolean;
  aeLocked?: boolean;
};

export type ProControlStatePayload = {
  cameraId?: string;
  isoMode: string;
  manualIso?: number;
  shutterMode: string;
  manualShutterSpeedNs?: number;
  focusMode: string;
  manualFocusDistanceDiopters?: number;
  wbMode: string;
  colorTemperatureKelvin?: number;
  rggbGains?: RggbGainsPayload;
  afLocked: boolean;
  aeLocked: boolean;
  isFixedFocus: boolean;
  isManualSensorSupported: boolean;
  isManualFocusSupported: boolean;
  isManualWhiteBalanceSupported: boolean;
  isAfLockSupported: boolean;
  isAeLockSupported: boolean;
  activePhysicalCameraId?: string;
};

export type SelectManualLensOptionsPayload = {
  cameraId: string;
  zoomRatio?: number;
};

export type ProTelemetryEventPayload = {
  cameraId: string;
  activePhysicalCameraId?: string;
  activeFocalLengthMm?: number;
  activeApertureFNumber?: number;
  iso?: number;
  shutterSpeedNs?: number;
  focusDistanceDiopters?: number;
  colorTemperature?: number;
  afLocked: boolean;
  aeLocked: boolean;
  isoMode: string;
  shutterMode: string;
  focusMode: string;
  wbMode: string;
  isFixedFocus: boolean;
  afState?: string;
  aeState?: string;
  awbState?: string;
  timestampMs: number;
};

export type MonitoringConfigPatchPayload = {
  histogramEnabled?: boolean;
  rgbHistogramEnabled?: boolean;
  focusPeakingEnabled?: boolean;
  focusPeakingColor?: string;
  focusPeakingSensitivity?: number;
  zebraEnabled?: boolean;
  zebraThreshold?: number;
};

export type MonitoringStatusPayload = {
  histogramEnabled: boolean;
  rgbHistogramEnabled: boolean;
  focusPeakingEnabled: boolean;
  focusPeakingActive: boolean;
  focusPeakingColor: string;
  focusPeakingSensitivity: number;
  zebraEnabled: boolean;
  zebraThreshold: number;
  isAnalyzerAttached: boolean;
  isFixedFocus: boolean;
};

export type HistogramUpdatedEventPayload = {
  cameraId: string;
  bins: ReadonlyArray<number>;
  redBins?: ReadonlyArray<number>;
  greenBins?: ReadonlyArray<number>;
  blueBins?: ReadonlyArray<number>;
  meanLuminance: number;
  shadowClippingRatio: number;
  highlightClippingRatio: number;
  sampleCount: number;
  timestampMs: number;
};

export type VideoConfigPatchPayload = {
  resolution?: string;
  fps?: number;
  stabilizationMode?: string;
  codec?: string;
  bitrateTier?: string;
  hdrMode?: string;
  audioInputId?: string;
};

export type VideoConfigPayload = {
  cameraId?: string;
  resolution: string;
  fps: number;
  stabilizationMode: string;
  codec: string;
  bitrateTier: string;
  targetBitrateBps: number;
  hdrMode: string;
  audioInputId: string;
  supportedResolutions: ReadonlyArray<string>;
  supportedFrameRates: ReadonlyArray<number>;
  supportedStabilizationModes: ReadonlyArray<string>;
  supportedCodecs: ReadonlyArray<string>;
  supportedHdrModes: ReadonlyArray<string>;
};

export type AudioInputDevicePayload = {
  id: string;
  deviceId?: number;
  name: string;
  type: string;
  isExternal: boolean;
  isDefault: boolean;
  sampleRates: ReadonlyArray<number>;
  channelCounts: ReadonlyArray<number>;
};

export type AudioInputsSnapshotPayload = {
  devices: ReadonlyArray<AudioInputDevicePayload>;
  selectedInputId: string;
  activeInputId: string;
  activeInputType: string;
  activeInputName: string;
  hasExternalMic: boolean;
  fallbackToBuiltin: boolean;
  timestampMs: number;
};

export type ProPresetCameraSettingsPayload = {
  cameraId?: string;
  lensFacing: string;
  zoomRatio?: number;
  aspectRatio: string;
  captureFormat: string;
  proPhotoMode: boolean;
  fullResolution: boolean;
  isoMode: string;
  manualIso?: number;
  shutterMode: string;
  manualShutterSpeedNs?: number;
  focusMode: string;
  manualFocusDistanceDiopters?: number;
  wbMode: string;
  colorTemperatureKelvin?: number;
  exposureCompensationIndex: number;
};

export type ProPresetVideoSettingsPayload = {
  resolution: string;
  fps: number;
  stabilizationMode: string;
  codec: string;
  bitrateTier: string;
  hdrMode: string;
  audioInputId: string;
};

export type ProShootingPresetPayload = {
  id: string;
  name: string;
  createdAtMs: number;
  updatedAtMs: number;
  cameraSettings: ProPresetCameraSettingsPayload;
  videoSettings: ProPresetVideoSettingsPayload;
};

export type SaveProPresetRequestPayload = {
  id?: string;
  name: string;
  cameraSettings?: ProPresetCameraSettingsPayload;
  videoSettings?: ProPresetVideoSettingsPayload;
};

export type ApplyProPresetResultPayload = {
  preset: ProShootingPresetPayload;
  proControls: ProControlStatePayload;
  stillConfig: StillCaptureConfigPayload;
  videoConfig: VideoConfigPayload;
};

export interface Spec extends TurboModule {
  getCameraCapabilities(): Promise<CameraCapabilityMatrixPayload>;
  startPreview(
    cameraId?: string,
    lensFacing?: string,
  ): Promise<CameraPreviewStatusPayload>;
  stopPreview(): Promise<CameraPreviewStatusPayload>;
  captureSmokePhoto(): Promise<SmokeCaptureResultPayload>;
  setZoomRatio(zoomRatio: number): Promise<CameraZoomStatePayload>;
  setLinearZoom(linearZoom: number): Promise<CameraZoomStatePayload>;
  focusAtPoint(
    normalizedX: number,
    normalizedY: number,
  ): Promise<CameraFocusStatePayload>;
  cancelFocusAndMetering(): Promise<CameraFocusStatePayload>;
  setExposureCompensationIndex(
    index: number,
  ): Promise<CameraExposureStatePayload>;
  setFlashMode(mode: string): Promise<CameraFlashStatePayload>;
  setAspectRatio(aspectRatio: string): Promise<CameraPreviewStatusPayload>;
  capturePhoto(
    options: CapturePhotoOptionsPayload,
  ): Promise<PhotoCaptureResultPayload>;
  startRecording(
    options: StartVideoRecordingOptionsPayload,
  ): Promise<VideoRecordingStatusPayload>;
  pauseRecording(): Promise<VideoRecordingStatusPayload>;
  resumeRecording(): Promise<VideoRecordingStatusPayload>;
  stopRecording(): Promise<VideoRecordingResultPayload>;
  getRecordingStatus(): Promise<VideoRecordingStatusPayload>;
  getCameraPreferences(): Promise<CameraPreferencesPayload>;
  updateCameraPreferences(
    patch: CameraPreferencesPatchPayload,
  ): Promise<CameraPreferencesPayload>;
  startOrientationUpdates(): Promise<boolean>;
  stopOrientationUpdates(): Promise<void>;
  getProControlState(): Promise<ProControlStatePayload>;
  setProControls(patch: ProControlsPatchPayload): Promise<ProControlStatePayload>;
  resetProControls(): Promise<ProControlStatePayload>;
  selectManualLens(
    options: SelectManualLensOptionsPayload,
  ): Promise<CameraPreviewStatusPayload>;
  getStillCaptureConfig(): Promise<StillCaptureConfigPayload>;
  setStillCaptureConfig(
    patch: StillCaptureConfigPatchPayload,
  ): Promise<StillCaptureConfigPayload>;
  startBurstCapture(
    options: BurstCaptureOptionsPayload,
  ): Promise<BurstCaptureStatusPayload>;
  stopBurstCapture(): Promise<BurstCaptureResultPayload>;
  getBurstCaptureStatus(): Promise<BurstCaptureStatusPayload>;
  getMonitoringConfig(): Promise<MonitoringStatusPayload>;
  setMonitoringConfig(
    patch: MonitoringConfigPatchPayload,
  ): Promise<MonitoringStatusPayload>;
  resetMonitoringConfig(): Promise<MonitoringStatusPayload>;
  getVideoConfig(): Promise<VideoConfigPayload>;
  setVideoConfig(patch: VideoConfigPatchPayload): Promise<VideoConfigPayload>;
  resetVideoConfig(): Promise<VideoConfigPayload>;
  getAudioInputs(): Promise<AudioInputsSnapshotPayload>;
  setPreferredAudioInput(inputId: string): Promise<AudioInputsSnapshotPayload>;
  getProPresets(): Promise<ReadonlyArray<ProShootingPresetPayload>>;
  saveProPreset(
    request: SaveProPresetRequestPayload,
  ): Promise<ProShootingPresetPayload>;
  saveCurrentAsProPreset(name: string): Promise<ProShootingPresetPayload>;
  applyProPreset(presetId: string): Promise<ApplyProPresetResultPayload>;
  renameProPreset(
    presetId: string,
    newName: string,
  ): Promise<ProShootingPresetPayload>;
  deleteProPreset(presetId: string): Promise<boolean>;

  readonly onCameraStateChanged: CodegenTypes.EventEmitter<CameraStateChangedEventPayload>;
  readonly onFocusStateChanged: CodegenTypes.EventEmitter<FocusStateChangedEventPayload>;
  readonly onZoomChanged: CodegenTypes.EventEmitter<ZoomChangedEventPayload>;
  readonly onShutter: CodegenTypes.EventEmitter<ShutterEventPayload>;
  readonly onVideoRecordingEvent: CodegenTypes.EventEmitter<VideoRecordingEventPayload>;
  readonly onDeviceOrientationChanged: CodegenTypes.EventEmitter<DeviceOrientationEventPayload>;
  readonly onProTelemetryChanged: CodegenTypes.EventEmitter<ProTelemetryEventPayload>;
  readonly onBurstCaptureEvent: CodegenTypes.EventEmitter<BurstCaptureEventPayload>;
  readonly onHistogramUpdated: CodegenTypes.EventEmitter<HistogramUpdatedEventPayload>;
  readonly onAudioInputsChanged: CodegenTypes.EventEmitter<AudioInputsSnapshotPayload>;
}

export default TurboModuleRegistry.get<Spec>('NativeCamera');
