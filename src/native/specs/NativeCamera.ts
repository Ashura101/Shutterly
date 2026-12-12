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
  sessionState?: string;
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
};

export type DeviceOrientationEventPayload = {
  rollDegrees: number;
  levelOffsetDegrees: number;
  orientationDegrees: number;
  isFlat: boolean;
  isLevel: boolean;
  timestampMs: number;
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

  readonly onCameraStateChanged: CodegenTypes.EventEmitter<CameraStateChangedEventPayload>;
  readonly onFocusStateChanged: CodegenTypes.EventEmitter<FocusStateChangedEventPayload>;
  readonly onZoomChanged: CodegenTypes.EventEmitter<ZoomChangedEventPayload>;
  readonly onShutter: CodegenTypes.EventEmitter<ShutterEventPayload>;
  readonly onVideoRecordingEvent: CodegenTypes.EventEmitter<VideoRecordingEventPayload>;
  readonly onDeviceOrientationChanged: CodegenTypes.EventEmitter<DeviceOrientationEventPayload>;
}

export default TurboModuleRegistry.get<Spec>('NativeCamera');
