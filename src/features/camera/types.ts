import type {
  CameraExposureState,
  CameraFlashMode,
  CameraFloatRange,
  CameraFocusState,
  CameraIntRange,
  CameraLensFacing,
  CameraLongRange,
  CameraVideoCapabilities,
  CameraWhiteBalanceMode,
  PhotoCaptureResult,
  StillCaptureFormat,
  VideoRecordingResult,
} from '../../native';

export type CameraCaptureMode = 'PHOTO' | 'PRO' | 'VIDEO';

export type PermissionStatus = 'checking' | 'granted' | 'denied' | 'blocked';

export type LensPresetOption = {
  id: string;
  label: string;
  targetCameraId?: string;
  zoomRatio: number;
  isDefault: boolean;
  isFixedFocus: boolean;
};

export type ManualLensOption = {
  id: string;
  label: string;
  subtitle?: string;
  cameraId: string;
  lensFacing: CameraLensFacing;
  zoomRatio: number;
  isFixedFocus: boolean;
  focalLengthMm?: number;
};

export type ProDialKind = 'ISO' | 'SHUTTER' | 'FOCUS' | 'WB' | 'EV' | 'LENS';

export type ActiveCameraCapabilities = {
  cameraId: string;
  lensFacing: CameraLensFacing;
  zoomRange: CameraFloatRange;
  evRange: CameraIntRange;
  evStep: number;
  supportsExposureCompensation: boolean;
  hasFlashUnit: boolean;
  supportsAutoFocus: boolean;
  isFixedFocus: boolean;
  supportsManualSensor: boolean;
  isoRange?: CameraIntRange;
  exposureTimeRangeNs?: CameraLongRange;
  minimumFocusDistanceDiopters?: number;
  hyperfocalDistanceDiopters?: number;
  supportsManualFocus: boolean;
  awbModes: ReadonlyArray<CameraWhiteBalanceMode>;
  supportsManualWhiteBalance: boolean;
  colorTemperatureRange?: CameraIntRange;
  supportsAfLock: boolean;
  supportsAeLock: boolean;
  supportsRaw: boolean;
  supportsHeif: boolean;
  supportsBurstCapture: boolean;
  supportedStillFormats: StillCaptureFormat[];
  supportsOpticalStabilization: boolean;
  videoCapabilities?: CameraVideoCapabilities;
};

export type FocusReticleState = {
  visible: boolean;
  normalizedX: number;
  normalizedY: number;
  state: CameraFocusState;
  isFixedFocus: boolean;
  aeMetered: boolean;
  updatedAtMs: number;
};

export type LatestCaptureItem =
  | {
      kind: 'photo';
      capturedAtMs: number;
      capturedEv?: number;
      isManualExposure?: boolean;
      result: PhotoCaptureResult;
    }
  | {
      kind: 'video';
      capturedAtMs: number;
      result: VideoRecordingResult;
    };

export type ViewfinderFrame = {
  left: number;
  top: number;
  width: number;
  height: number;
};

export type ExposureDisplayState = Pick<
  CameraExposureState,
  | 'exposureCompensationIndex'
  | 'minIndex'
  | 'maxIndex'
  | 'stepEv'
  | 'exposureCompensationEv'
  | 'isSupported'
>;

export type CameraUiNotice = {
  tone: 'info' | 'warning' | 'error';
  message: string;
  actionLabel?: string;
  onAction?: () => void;
};

export type FlashOptionMode = CameraFlashMode;