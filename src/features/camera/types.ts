import type {
  CameraExposureState,
  CameraFlashMode,
  CameraFloatRange,
  CameraFocusState,
  CameraIntRange,
  CameraLensFacing,
  PhotoCaptureResult,
  VideoRecordingResult,
} from '../../native';

export type CameraCaptureMode = 'PHOTO' | 'VIDEO';

export type PermissionStatus = 'checking' | 'granted' | 'denied' | 'blocked';

export type LensPresetOption = {
  id: string;
  label: string;
  targetCameraId?: string;
  zoomRatio: number;
  isDefault: boolean;
  isFixedFocus: boolean;
};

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
