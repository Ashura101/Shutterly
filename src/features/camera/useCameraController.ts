import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AppState,
  Linking,
  PermissionsAndroid,
  Platform,
  type AppStateStatus,
} from 'react-native';
import {
  addAudioInputsListener,
  addBurstCaptureListener,
  addCameraStateListener,
  addDeviceOrientationListener,
  addFocusStateListener,
  addHistogramListener,
  addProTelemetryListener,
  addShutterListener,
  addVideoRecordingListener,
  addZoomChangedListener,
  applyProPreset,
  capturePhoto,
  clampColorTemperatureKelvin,
  clampExposureCompensationIndex,
  clampFocusDistanceDiopters,
  clampFocusPeakingSensitivity,
  clampIso,
  clampShutterSpeedNs,
  clampZebraThreshold,
  clampZoomRatio,
  deleteProPreset,
  focusCameraAtPoint,
  getAudioInputs,
  getCameraCapabilities,
  getCameraPreferences,
  getMonitoringConfig,
  getProControlState,
  getProPresets,
  getStillCaptureConfig,
  getSupportedStillResolutions,
  getVideoConfig,
  isNativeCameraAvailable,
  pauseVideoRecording,
  renameProPreset,
  resetProControls,
  resetVideoConfig,
  resumeVideoRecording,
  saveCurrentAsProPreset,
  selectManualLens,
  setCameraAspectRatio,
  setCameraExposureCompensation,
  setCameraFlashMode,
  setCameraZoomRatio,
  setMonitoringConfig,
  setPreferredAudioInput,
  setProControls,
  setStillCaptureConfig,
  setVideoConfig,
  startBurstCapture,
  startCameraPreview,
  startDeviceOrientationUpdates,
  startVideoRecording,
  stopBurstCapture,
  stopCameraPreview,
  stopDeviceOrientationUpdates,
  stopVideoRecording,
  updateCameraPreferences,
  type AudioInputsSnapshot,
  type BurstCaptureStatus,
  type CameraAspectRatio,
  type CameraCapabilityMatrix,
  type CameraFlashMode,
  type CameraLensFacing,
  type CameraPreferences,
  type CameraStateChangedEvent,
  type CameraTimerSeconds,
  type DeviceOrientationEvent,
  type HistogramUpdatedEvent,
  type MonitoringConfigPatch,
  type MonitoringStatus,
  type ProControlState,
  type ProControlsPatch,
  type ProShootingPreset,
  type ProTelemetryEvent,
  type StillCaptureConfig,
  type StillCaptureConfigPatch,
  type StillResolutionOption,
  type VideoConfig,
  type VideoConfigPatch,
  type VideoRecordingStatus,
} from '../../native';
import {
  deriveLensPresets,
  deriveManualLensOptions,
  findActiveCameraDevice,
  resolveActiveCameraCapabilities,
  selectActiveManualLensId,
  selectActivePresetId,
} from './cameraCapabilities';
import {
  cycleAspectRatio,
  cycleFlashMode,
  cycleTimerSeconds,
} from './cameraGeometry';
import type {
  ActiveCameraCapabilities,
  CameraCaptureMode,
  ExposureDisplayState,
  FocusReticleState,
  LatestCaptureItem,
  LensPresetOption,
  ManualLensOption,
  PermissionStatus,
  ProDialKind,
} from './types';

const RETICLE_AUTO_HIDE_MS = 4000;
const SHUTTER_FLASH_DURATION_MS = 120;
const GESTURE_THROTTLE_MS = 45;

const DEFAULT_ORIENTATION: DeviceOrientationEvent = {
  rollDegrees: 0,
  levelOffsetDegrees: 0,
  orientationDegrees: 0,
  isFlat: false,
  isLevel: true,
  timestampMs: 0,
};

const DEFAULT_RECORDING_STATUS: VideoRecordingStatus = {
  state: 'IDLE',
  isRecording: false,
  isPaused: false,
  hasAudio: false,
  audioPermissionGranted: false,
  mutedFallback: false,
  elapsedDurationMs: 0,
  bytesWritten: 0,
};

const DEFAULT_PRO_CONTROL_STATE: ProControlState = {
  isoMode: 'AUTO',
  shutterMode: 'AUTO',
  focusMode: 'AUTO',
  wbMode: 'AUTO',
  afLocked: false,
  aeLocked: false,
  isFixedFocus: false,
  isManualSensorSupported: false,
  isManualFocusSupported: false,
  isManualWhiteBalanceSupported: false,
  isAfLockSupported: true,
  isAeLockSupported: false,
};

const DEFAULT_STILL_CONFIG: StillCaptureConfig = {
  format: 'JPEG',
  proPhotoMode: false,
  fullResolution: false,
  aspectRatio: '4:3',
  requiresFullResStillBinding: false,
};

const DEFAULT_BURST_STATUS: BurstCaptureStatus = {
  state: 'IDLE',
  captureFormat: 'JPEG',
  isActive: false,
  framesCaptured: 0,
  framesSaved: 0,
  failedFrames: 0,
  inFlightCaptures: 0,
  inFlightSaves: 0,
  maxFrames: 20,
};

const DEFAULT_MONITORING_STATUS: MonitoringStatus = {
  histogramEnabled: false,
  rgbHistogramEnabled: false,
  focusPeakingEnabled: false,
  focusPeakingActive: false,
  focusPeakingColor: 'RED',
  focusPeakingSensitivity: 0.5,
  zebraEnabled: false,
  zebraThreshold: 0.95,
  isAnalyzerAttached: false,
  isFixedFocus: false,
};

const DEFAULT_VIDEO_CONFIG: VideoConfig = {
  resolution: '4K',
  fps: 30,
  stabilizationMode: 'EIS',
  codec: 'H264',
  bitrateTier: 'STANDARD',
  targetBitrateBps: 45_000_000,
  hdrMode: 'SDR',
  audioInputId: 'auto',
  supportedResolutions: ['720P', '1080P', '4K'],
  supportedFrameRates: [24, 30],
  supportedStabilizationModes: ['OFF', 'EIS'],
  supportedCodecs: ['H264', 'HEVC'],
  supportedHdrModes: ['SDR'],
};

const DEFAULT_AUDIO_INPUTS: AudioInputsSnapshot = {
  devices: [
    {
      id: 'builtin',
      name: 'Built-in Microphone',
      type: 'BUILTIN',
      isExternal: false,
      isDefault: true,
      sampleRates: [48000],
      channelCounts: [1, 2],
    },
  ],
  selectedInputId: 'auto',
  activeInputId: 'builtin',
  activeInputType: 'BUILTIN',
  activeInputName: 'Built-in Microphone',
  hasExternalMic: false,
  fallbackToBuiltin: false,
  timestampMs: 0,
};

async function checkAndroidPermission(
  permission: (typeof PermissionsAndroid.PERMISSIONS)[keyof typeof PermissionsAndroid.PERMISSIONS],
): Promise<boolean> {
  if (Platform.OS !== 'android') {
    return true;
  }
  return PermissionsAndroid.check(permission);
}

async function requestAndroidPermission(
  permission: (typeof PermissionsAndroid.PERMISSIONS)[keyof typeof PermissionsAndroid.PERMISSIONS],
): Promise<PermissionStatus> {
  if (Platform.OS !== 'android') {
    return 'granted';
  }
  const alreadyGranted = await PermissionsAndroid.check(permission);
  if (alreadyGranted) {
    return 'granted';
  }
  const result = await PermissionsAndroid.request(permission);
  if (result === PermissionsAndroid.RESULTS.GRANTED) {
    return 'granted';
  }
  if (result === PermissionsAndroid.RESULTS.NEVER_ASK_AGAIN) {
    return 'blocked';
  }
  return 'denied';
}

export type CameraControllerState = {
  nativeAvailable: boolean;
  cameraPermission: PermissionStatus;
  audioPermission: PermissionStatus;
  capabilityMatrix: CameraCapabilityMatrix | null;
  activeCapabilities: ActiveCameraCapabilities;
  lensPresets: LensPresetOption[];
  activePresetId: string | null;
  manualLensOptions: ManualLensOption[];
  activeManualLensId: string | null;
  captureMode: CameraCaptureMode;
  lensFacing: CameraLensFacing;
  activeCameraId: string | undefined;
  isPreviewActive: boolean;
  sessionState: CameraStateChangedEvent['sessionState'];
  cameraError: string | null;
  actionError: string | null;
  aspectRatio: CameraAspectRatio;
  timerSeconds: CameraTimerSeconds;
  flashMode: CameraFlashMode;
  gridEnabled: boolean;
  levelEnabled: boolean;
  zoomRatio: number;
  exposure: ExposureDisplayState;
  focusReticle: FocusReticleState | null;
  countdownRemaining: number | null;
  isCapturing: boolean;
  shutterFlashVisible: boolean;
  recordingStatus: VideoRecordingStatus;
  displayRecordingDurationMs: number;
  latestCapture: LatestCaptureItem | null;
  orientation: DeviceOrientationEvent;
  proControlState: ProControlState;
  proTelemetry: ProTelemetryEvent | null;
  activeProDial: ProDialKind | null;
  stillConfig: StillCaptureConfig;
  supportedStillResolutions: StillResolutionOption[];
  burstStatus: BurstCaptureStatus;
  monitoringStatus: MonitoringStatus;
  histogram: HistogramUpdatedEvent | null;
  videoConfig: VideoConfig;
  audioInputs: AudioInputsSnapshot;
  presets: ProShootingPreset[];
};

export type CameraControllerActions = {
  requestCameraPermission: () => Promise<void>;
  requestAudioPermission: () => Promise<void>;
  openAppSettings: () => Promise<void>;
  retryPreview: () => Promise<void>;
  clearActionError: () => void;
  selectCaptureMode: (mode: CameraCaptureMode) => Promise<void>;
  cycleFlash: () => Promise<void>;
  cycleTimer: () => Promise<void>;
  cycleAspect: () => Promise<void>;
  toggleGrid: () => Promise<void>;
  toggleLevel: () => Promise<void>;
  flipCamera: () => Promise<void>;
  selectLensPreset: (preset: LensPresetOption) => Promise<void>;
  selectManualLensOption: (option: ManualLensOption) => Promise<void>;
  handlePinchZoom: (nextZoomRatio: number, isFinal: boolean) => void;
  handleTapToFocus: (normalizedX: number, normalizedY: number) => Promise<void>;
  handleChangeExposureIndex: (index: number, isFinal: boolean) => void;
  setReticleInteracting: (interacting: boolean) => void;
  triggerPrimaryCapture: () => Promise<void>;
  startBurst: () => Promise<void>;
  stopBurst: () => Promise<void>;
  cancelCountdown: () => void;
  togglePauseResumeRecording: () => Promise<void>;
  setActiveProDial: (dial: ProDialKind | null) => void;
  updateProControls: (patch: ProControlsPatch, isFinal?: boolean) => Promise<void>;
  resetProControlsToAuto: () => Promise<void>;
  toggleAfLock: () => Promise<void>;
  toggleAeLock: () => Promise<void>;
  updateStillConfig: (patch: StillCaptureConfigPatch) => Promise<void>;
  updateMonitoringConfig: (patch: MonitoringConfigPatch) => Promise<void>;
  toggleHistogram: () => Promise<void>;
  toggleRgbHistogram: () => Promise<void>;
  toggleFocusPeaking: () => Promise<void>;
  toggleZebra: () => Promise<void>;
  updateVideoConfig: (patch: VideoConfigPatch) => Promise<void>;
  resetVideoSettings: () => Promise<void>;
  selectAudioInput: (inputId: string) => Promise<void>;
  saveCurrentPreset: (name: string) => Promise<void>;
  applyPreset: (presetId: string) => Promise<void>;
  renamePreset: (presetId: string, newName: string) => Promise<void>;
  deletePreset: (presetId: string) => Promise<void>;
};

export function useCameraController(): CameraControllerState &
  CameraControllerActions {
  const nativeAvailable = isNativeCameraAvailable();

  const [cameraPermission, setCameraPermission] = useState<PermissionStatus>(
    Platform.OS === 'android' ? 'checking' : 'granted',
  );
  const [audioPermission, setAudioPermission] = useState<PermissionStatus>(
    Platform.OS === 'android' ? 'checking' : 'granted',
  );
  const [capabilityMatrix, setCapabilityMatrix] =
    useState<CameraCapabilityMatrix | null>(null);
  const [captureMode, setCaptureMode] = useState<CameraCaptureMode>('PHOTO');
  const [lensFacing, setLensFacing] = useState<CameraLensFacing>('BACK');
  const [activeCameraId, setActiveCameraId] = useState<string | undefined>(
    undefined,
  );
  const [isPreviewActive, setIsPreviewActive] = useState(false);
  const [sessionState, setSessionState] =
    useState<CameraStateChangedEvent['sessionState']>('IDLE');
  const [cameraError, setCameraError] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);

  const [aspectRatio, setAspectRatio] = useState<CameraAspectRatio>('4:3');
  const [timerSeconds, setTimerSeconds] = useState<CameraTimerSeconds>(0);
  const [flashMode, setFlashMode] = useState<CameraFlashMode>('OFF');
  const [gridEnabled, setGridEnabled] = useState(false);
  const [levelEnabled, setLevelEnabled] = useState(false);

  const [zoomRatio, setZoomRatio] = useState(1.0);
  const [exposureIndex, setExposureIndex] = useState(0);
  const [focusReticle, setFocusReticle] = useState<FocusReticleState | null>(
    null,
  );
  const [countdownRemaining, setCountdownRemaining] = useState<number | null>(
    null,
  );
  const [isCapturing, setIsCapturing] = useState(false);
  const [shutterFlashVisible, setShutterFlashVisible] = useState(false);
  const [recordingStatus, setRecordingStatus] = useState<VideoRecordingStatus>(
    DEFAULT_RECORDING_STATUS,
  );
  const [displayRecordingDurationMs, setDisplayRecordingDurationMs] =
    useState(0);
  const [latestCapture, setLatestCapture] = useState<LatestCaptureItem | null>(
    null,
  );
  const [orientation, setOrientation] =
    useState<DeviceOrientationEvent>(DEFAULT_ORIENTATION);

  const [proControlState, setProControlState] = useState<ProControlState>(
    DEFAULT_PRO_CONTROL_STATE,
  );
  const [proTelemetry, setProTelemetry] = useState<ProTelemetryEvent | null>(
    null,
  );
  const [activeProDial, setActiveProDial] = useState<ProDialKind | null>(null);
  const [stillConfig, setStillConfig] =
    useState<StillCaptureConfig>(DEFAULT_STILL_CONFIG);
  const [burstStatus, setBurstStatus] =
    useState<BurstCaptureStatus>(DEFAULT_BURST_STATUS);
  const [monitoringStatus, setMonitoringStatus] = useState<MonitoringStatus>(
    DEFAULT_MONITORING_STATUS,
  );
  const [histogram, setHistogram] = useState<HistogramUpdatedEvent | null>(
    null,
  );
  const [videoConfig, setVideoConfigState] =
    useState<VideoConfig>(DEFAULT_VIDEO_CONFIG);
  const [audioInputs, setAudioInputs] =
    useState<AudioInputsSnapshot>(DEFAULT_AUDIO_INPUTS);
  const [presets, setPresets] = useState<ProShootingPreset[]>([]);

  const isMountedRef = useRef(true);
  const audioPromptedInVideoRef = useRef(false);
  const isPinchingRef = useRef(false);
  const isEvDraggingRef = useRef(false);
  const lastZoomDispatchMsRef = useRef(0);
  const lastEvDispatchMsRef = useRef(0);
  const lastProDispatchMsRef = useRef(0);
  const countdownTimerRef = useRef<ReturnType<typeof setInterval> | null>(null);
  const reticleHideTimerRef = useRef<ReturnType<typeof setTimeout> | null>(
    null,
  );
  const shutterFlashTimerRef = useRef<ReturnType<typeof setTimeout> | null>(
    null,
  );
  const recordingTickAnchorRef = useRef<{
    baseDurationMs: number;
    anchorMs: number;
  } | null>(null);

  // Refs for latest values inside callbacks/timers
  const prefsRef = useRef<CameraPreferences>({
    lensFacing: 'BACK',
    aspectRatio: '4:3',
    timerSeconds: 0,
    flashMode: 'OFF',
    gridEnabled: false,
    levelEnabled: false,
  });
  const orientationRef = useRef(orientation);
  orientationRef.current = orientation;
  const flashModeRef = useRef(flashMode);
  flashModeRef.current = flashMode;
  const aspectRatioRef = useRef(aspectRatio);
  aspectRatioRef.current = aspectRatio;
  const captureModeRef = useRef(captureMode);
  captureModeRef.current = captureMode;
  const lensFacingRef = useRef(lensFacing);
  lensFacingRef.current = lensFacing;
  const cameraPermissionRef = useRef(cameraPermission);
  cameraPermissionRef.current = cameraPermission;
  const activeCameraIdRef = useRef(activeCameraId);
  activeCameraIdRef.current = activeCameraId;
  const audioPermissionRef = useRef(audioPermission);
  audioPermissionRef.current = audioPermission;
  const proControlStateRef = useRef(proControlState);
  proControlStateRef.current = proControlState;
  const stillConfigRef = useRef(stillConfig);
  stillConfigRef.current = stillConfig;
  const burstStatusRef = useRef(burstStatus);
  burstStatusRef.current = burstStatus;
  const monitoringStatusRef = useRef(monitoringStatus);
  monitoringStatusRef.current = monitoringStatus;
  const videoConfigRef = useRef(videoConfig);
  videoConfigRef.current = videoConfig;

  const activeCapabilities = useMemo(
    () =>
      resolveActiveCameraCapabilities(
        capabilityMatrix,
        activeCameraId,
        lensFacing,
        zoomRatio,
      ),
    [activeCameraId, capabilityMatrix, lensFacing, zoomRatio],
  );
  const activeCapabilitiesRef = useRef(activeCapabilities);
  activeCapabilitiesRef.current = activeCapabilities;

  const lensPresets = useMemo(
    () => deriveLensPresets(capabilityMatrix, lensFacing),
    [capabilityMatrix, lensFacing],
  );

  const activePresetId = useMemo(
    () => selectActivePresetId(lensPresets, activeCameraId, zoomRatio),
    [activeCameraId, lensPresets, zoomRatio],
  );

  const manualLensOptions = useMemo(
    () => deriveManualLensOptions(capabilityMatrix),
    [capabilityMatrix],
  );

  const activeManualLensId = useMemo(
    () =>
      selectActiveManualLensId(
        manualLensOptions,
        activeCameraId,
        lensFacing,
        zoomRatio,
      ),
    [activeCameraId, lensFacing, manualLensOptions, zoomRatio],
  );

  const supportedStillResolutions = useMemo(
    () =>
      getSupportedStillResolutions(
        findActiveCameraDevice(capabilityMatrix, activeCameraId, lensFacing),
        aspectRatio,
      ),
    [activeCameraId, aspectRatio, capabilityMatrix, lensFacing],
  );

  const exposure: ExposureDisplayState = useMemo(
    () => ({
      exposureCompensationIndex: exposureIndex,
      minIndex: activeCapabilities.evRange.min,
      maxIndex: activeCapabilities.evRange.max,
      stepEv: activeCapabilities.evStep,
      exposureCompensationEv: exposureIndex * activeCapabilities.evStep,
      isSupported: activeCapabilities.supportsExposureCompensation,
    }),
    [activeCapabilities, exposureIndex],
  );
  const exposureRef = useRef(exposure);
  exposureRef.current = exposure;

  const clearReticleTimer = useCallback(() => {
    if (reticleHideTimerRef.current != null) {
      clearTimeout(reticleHideTimerRef.current);
      reticleHideTimerRef.current = null;
    }
  }, []);

  const scheduleReticleAutoHide = useCallback(() => {
    clearReticleTimer();
    reticleHideTimerRef.current = setTimeout(() => {
      if (!isMountedRef.current || isEvDraggingRef.current) {
        return;
      }
      setFocusReticle(prev => (prev ? { ...prev, visible: false } : null));
    }, RETICLE_AUTO_HIDE_MS);
  }, [clearReticleTimer]);

  const clearCountdownTimer = useCallback(() => {
    if (countdownTimerRef.current != null) {
      clearInterval(countdownTimerRef.current);
      countdownTimerRef.current = null;
    }
  }, []);

  const triggerShutterFlash = useCallback(() => {
    if (shutterFlashTimerRef.current != null) {
      clearTimeout(shutterFlashTimerRef.current);
    }
    setShutterFlashVisible(true);
    shutterFlashTimerRef.current = setTimeout(() => {
      if (isMountedRef.current) {
        setShutterFlashVisible(false);
      }
    }, SHUTTER_FLASH_DURATION_MS);
  }, []);

  const syncProAndVideoRuntimeState = useCallback(async () => {
    if (!isNativeCameraAvailable()) {
      return;
    }
    const [proState, still, monitoring, video, audio, savedPresets] =
      await Promise.all([
        getProControlState().catch(() => null),
        getStillCaptureConfig().catch(() => null),
        getMonitoringConfig().catch(() => null),
        getVideoConfig().catch(() => null),
        getAudioInputs().catch(() => null),
        getProPresets().catch(() => null),
      ]);
    if (!isMountedRef.current) {
      return;
    }
    if (proState) setProControlState(proState);
    if (still) setStillConfig(still);
    if (monitoring) setMonitoringStatus(monitoring);
    if (video) setVideoConfigState(video);
    if (audio) setAudioInputs(audio);
    if (savedPresets) setPresets([...savedPresets]);
  }, []);

  const startSessionWithPrefs = useCallback(
    async (
      targetFacing: CameraLensFacing,
      targetCameraId: string | undefined,
      targetAspect: CameraAspectRatio,
      targetFlash: CameraFlashMode,
      matrixSnapshot: CameraCapabilityMatrix | null,
    ) => {
      if (!isNativeCameraAvailable()) {
        return;
      }
      setCameraError(null);
      try {
        const status = await startCameraPreview({
          cameraId: targetCameraId,
          lensFacing: targetFacing,
        });
        if (!isMountedRef.current) {
          return;
        }
        setIsPreviewActive(status.isPreviewActive);
        setActiveCameraId(status.activeCameraId);
        if (status.lensFacing === 'FRONT' || status.lensFacing === 'BACK') {
          setLensFacing(status.lensFacing);
        } else {
          setLensFacing(targetFacing);
        }
        if (status.sessionState) {
          setSessionState(
            status.sessionState as CameraStateChangedEvent['sessionState'],
          );
        }
        setExposureIndex(0);
        setZoomRatio(1.0);

        if (targetAspect !== '4:3') {
          await setCameraAspectRatio(targetAspect).catch(() => undefined);
        }

        const caps = resolveActiveCameraCapabilities(
          matrixSnapshot,
          status.activeCameraId,
          targetFacing,
          1.0,
        );
        if (caps.hasFlashUnit && targetFlash !== 'OFF') {
          const applied = await setCameraFlashMode(targetFlash).catch(
            () => null,
          );
          if (isMountedRef.current && applied) {
            setFlashMode(applied.activeMode);
          }
        } else if (!caps.hasFlashUnit && targetFlash !== 'OFF') {
          setFlashMode('OFF');
        }
        await syncProAndVideoRuntimeState();
      } catch (err) {
        if (!isMountedRef.current) {
          return;
        }
        setCameraError(
          err instanceof Error ? err.message : 'Failed to start camera preview',
        );
      }
    },
    [syncProAndVideoRuntimeState],
  );

  // Initial mount: permissions, preferences, capabilities, event listeners
  useEffect(() => {
    isMountedRef.current = true;
    let active = true;
    const subscriptions: Array<{ remove: () => void }> = [];

    const bootstrap = async () => {
      if (!nativeAvailable) {
        return;
      }

      const [camStatus, micGranted] = await Promise.all([
        requestAndroidPermission(PermissionsAndroid.PERMISSIONS.CAMERA),
        checkAndroidPermission(PermissionsAndroid.PERMISSIONS.RECORD_AUDIO),
      ]);

      if (!active || !isMountedRef.current) {
        return;
      }
      setCameraPermission(camStatus);
      setAudioPermission(micGranted ? 'granted' : 'denied');

      const [prefsResult, matrixResult] = await Promise.all([
        getCameraPreferences().catch(() => null),
        getCameraCapabilities().catch(() => null),
      ]);

      if (!active || !isMountedRef.current) {
        return;
      }

      if (matrixResult) {
        setCapabilityMatrix(matrixResult);
      }

      const resolvedPrefs: CameraPreferences = prefsResult ?? prefsRef.current;
      prefsRef.current = resolvedPrefs;
      setLensFacing(resolvedPrefs.lensFacing);
      setActiveCameraId(resolvedPrefs.activeCameraId);
      setAspectRatio(resolvedPrefs.aspectRatio);
      setTimerSeconds(resolvedPrefs.timerSeconds);
      setFlashMode(resolvedPrefs.flashMode);
      setGridEnabled(resolvedPrefs.gridEnabled);
      setLevelEnabled(resolvedPrefs.levelEnabled);

      if (camStatus === 'granted') {
        await startSessionWithPrefs(
          resolvedPrefs.lensFacing,
          resolvedPrefs.activeCameraId,
          resolvedPrefs.aspectRatio,
          resolvedPrefs.flashMode,
          matrixResult,
        );
      } else {
        await syncProAndVideoRuntimeState();
      }
    };

    if (nativeAvailable) {
      try {
        subscriptions.push(
          addCameraStateListener(event => {
            if (!isMountedRef.current) return;
            setSessionState(event.sessionState);
            setIsPreviewActive(event.isPreviewActive);
            if (event.activeCameraId) {
              setActiveCameraId(event.activeCameraId);
            }
            if (event.lensFacing === 'FRONT' || event.lensFacing === 'BACK') {
              setLensFacing(event.lensFacing);
            }
            if (event.sessionState === 'ERROR' && event.errorMessage) {
              setCameraError(event.errorMessage);
            } else if (event.sessionState === 'PREVIEWING') {
              setCameraError(null);
            }
          }),
        );

        subscriptions.push(
          addFocusStateListener(event => {
            if (!isMountedRef.current) return;
            if (event.state === 'IDLE') {
              setFocusReticle(prev =>
                prev ? { ...prev, visible: false, state: 'IDLE' } : null,
              );
              return;
            }
            if (event.normalizedX != null && event.normalizedY != null) {
              setFocusReticle({
                visible: true,
                normalizedX: event.normalizedX,
                normalizedY: event.normalizedY,
                state: event.state,
                isFixedFocus: event.isFixedFocus,
                aeMetered: event.aeMetered,
                updatedAtMs: event.timestampMs,
              });
              scheduleReticleAutoHide();
            }
          }),
        );

        subscriptions.push(
          addZoomChangedListener(event => {
            if (!isMountedRef.current || isPinchingRef.current) return;
            setZoomRatio(event.zoomRatio);
          }),
        );

        subscriptions.push(
          addShutterListener(() => {
            if (!isMountedRef.current) return;
            triggerShutterFlash();
          }),
        );

        subscriptions.push(
          addVideoRecordingListener(event => {
            if (!isMountedRef.current) return;
            const nextStatus: VideoRecordingStatus = {
              state: event.state,
              cameraId: event.cameraId,
              lensFacing: event.lensFacing,
              isRecording: event.isRecording,
              isPaused: event.isPaused,
              hasAudio: event.hasAudio,
              audioPermissionGranted: event.audioPermissionGranted,
              mutedFallback: event.mutedFallback,
              elapsedDurationMs: event.elapsedDurationMs,
              bytesWritten: event.bytesWritten,
              outputUri: event.outputUri,
              errorCode: event.errorCode,
              errorMessage: event.errorMessage,
              activeAudioInputId: event.activeAudioInputId,
              activeAudioInputName: event.activeAudioInputName,
              activeAudioInputType: event.activeAudioInputType,
              audioFallbackToBuiltin: event.audioFallbackToBuiltin,
            };
            setRecordingStatus(nextStatus);
            setDisplayRecordingDurationMs(event.elapsedDurationMs);

            if (event.state === 'RECORDING') {
              recordingTickAnchorRef.current = {
                baseDurationMs: event.elapsedDurationMs,
                anchorMs: Date.now(),
              };
            } else if (
              event.state === 'PAUSED' ||
              event.state === 'IDLE' ||
              event.state === 'FINALIZED' ||
              event.state === 'ERROR'
            ) {
              recordingTickAnchorRef.current = null;
            }

            if (event.state === 'ERROR' && event.errorMessage) {
              setActionError(event.errorMessage);
            }
          }),
        );

        subscriptions.push(
          addDeviceOrientationListener(event => {
            if (!isMountedRef.current) return;
            setOrientation(event);
          }),
        );
        startDeviceOrientationUpdates().catch(() => undefined);

        if (typeof addProTelemetryListener === 'function') {
          subscriptions.push(
            addProTelemetryListener(event => {
              if (!isMountedRef.current) return;
              setProTelemetry(event);
            }),
          );
        }

        if (typeof addBurstCaptureListener === 'function') {
          subscriptions.push(
            addBurstCaptureListener(event => {
              if (!isMountedRef.current) return;
              setBurstStatus({
                burstId: event.burstId,
                state: event.state,
                cameraId: event.cameraId,
                lensFacing: event.lensFacing,
                captureFormat: event.captureFormat,
                isActive: event.isActive,
                framesCaptured: event.framesCaptured,
                framesSaved: event.framesSaved,
                failedFrames: event.failedFrames,
                inFlightCaptures: event.inFlightCaptures,
                inFlightSaves: event.inFlightSaves,
                maxFrames: event.maxFrames,
                latestMediaUri: event.latestMediaUri,
                latestThumbnailUri: event.latestThumbnailUri,
                errorMessage: event.errorMessage,
              });
              if (event.state === 'ERROR' && event.errorMessage) {
                setActionError(event.errorMessage);
              }
            }),
          );
        }

        if (typeof addHistogramListener === 'function') {
          subscriptions.push(
            addHistogramListener(event => {
              if (!isMountedRef.current) return;
              setHistogram(event);
            }),
          );
        }

        if (typeof addAudioInputsListener === 'function') {
          subscriptions.push(
            addAudioInputsListener(snapshot => {
              if (!isMountedRef.current) return;
              setAudioInputs(snapshot);
            }),
          );
        }
      } catch {
        // Native event emitter unavailable in test/mock runtime
      }
    }

    bootstrap();

    return () => {
      active = false;
      isMountedRef.current = false;
      clearCountdownTimer();
      clearReticleTimer();
      if (shutterFlashTimerRef.current != null) {
        clearTimeout(shutterFlashTimerRef.current);
      }
      subscriptions.forEach(sub => {
        try {
          sub.remove();
        } catch {
          // Ignore teardown errors
        }
      });
      if (nativeAvailable) {
        stopDeviceOrientationUpdates().catch(() => undefined);
        stopCameraPreview().catch(() => undefined);
      }
    };
  }, [
    clearCountdownTimer,
    clearReticleTimer,
    nativeAvailable,
    scheduleReticleAutoHide,
    startSessionWithPrefs,
    syncProAndVideoRuntimeState,
    triggerShutterFlash,
  ]);

  // Re-check permissions when returning from Android Settings
  useEffect(() => {
    if (!nativeAvailable || Platform.OS !== 'android') {
      return;
    }
    const handleAppState = async (nextState: AppStateStatus) => {
      if (nextState !== 'active' || !isMountedRef.current) {
        return;
      }
      const [hasCam, hasMic] = await Promise.all([
        checkAndroidPermission(PermissionsAndroid.PERMISSIONS.CAMERA),
        checkAndroidPermission(PermissionsAndroid.PERMISSIONS.RECORD_AUDIO),
      ]);
      if (!isMountedRef.current) {
        return;
      }
      setAudioPermission(hasMic ? 'granted' : prev => (prev === 'blocked' ? 'blocked' : 'denied'));
      if (hasCam) {
        const wasGranted = cameraPermissionRef.current === 'granted';
        setCameraPermission('granted');
        if (!wasGranted) {
          startSessionWithPrefs(
            lensFacingRef.current,
            activeCameraIdRef.current,
            aspectRatioRef.current,
            flashModeRef.current,
            capabilityMatrix,
          );
        }
      }
    };
    const sub = AppState.addEventListener('change', handleAppState);
    return () => {
      sub.remove();
    };
  }, [capabilityMatrix, nativeAvailable, startSessionWithPrefs]);

  // Smooth 250ms client elapsed timer while actively recording
  useEffect(() => {
    if (recordingStatus.state !== 'RECORDING') {
      return;
    }
    if (!recordingTickAnchorRef.current) {
      recordingTickAnchorRef.current = {
        baseDurationMs: recordingStatus.elapsedDurationMs,
        anchorMs: Date.now(),
      };
    }
    const interval = setInterval(() => {
      if (!isMountedRef.current || !recordingTickAnchorRef.current) {
        return;
      }
      const { baseDurationMs, anchorMs } = recordingTickAnchorRef.current;
      setDisplayRecordingDurationMs(baseDurationMs + (Date.now() - anchorMs));
    }, 250);
    return () => {
      clearInterval(interval);
    };
  }, [recordingStatus.elapsedDurationMs, recordingStatus.state]);

  const requestCameraPermission = useCallback(async () => {
    const status = await requestAndroidPermission(
      PermissionsAndroid.PERMISSIONS.CAMERA,
    );
    if (!isMountedRef.current) return;
    setCameraPermission(status);
    if (status === 'granted') {
      await startSessionWithPrefs(
        lensFacingRef.current,
        activeCameraIdRef.current,
        aspectRatioRef.current,
        flashModeRef.current,
        capabilityMatrix,
      );
    }
  }, [capabilityMatrix, startSessionWithPrefs]);

  const requestAudioPermission = useCallback(async () => {
    const status = await requestAndroidPermission(
      PermissionsAndroid.PERMISSIONS.RECORD_AUDIO,
    );
    if (!isMountedRef.current) return;
    setAudioPermission(status);
  }, []);

  const openAppSettings = useCallback(async () => {
    await Linking.openSettings().catch(() => undefined);
  }, []);

  const retryPreview = useCallback(async () => {
    await startSessionWithPrefs(
      lensFacingRef.current,
      activeCameraIdRef.current,
      aspectRatioRef.current,
      flashModeRef.current,
      capabilityMatrix,
    );
  }, [capabilityMatrix, startSessionWithPrefs]);

  const clearActionError = useCallback(() => {
    setActionError(null);
  }, []);

  const selectCaptureMode = useCallback(
    async (mode: CameraCaptureMode) => {
      if (
        recordingStatus.isRecording ||
        isCapturing ||
        burstStatusRef.current.isActive ||
        countdownRemaining != null
      ) {
        return;
      }
      setCaptureMode(mode);
      setActionError(null);
      if (mode !== 'PRO') {
        setActiveProDial(null);
      }

      if (isNativeCameraAvailable()) {
        if (mode === 'PRO') {
          const updated = await setStillCaptureConfig({
            proPhotoMode: true,
          }).catch(() => null);
          if (isMountedRef.current && updated) {
            setStillConfig(updated);
          }
          await syncProAndVideoRuntimeState();
        } else if (stillConfigRef.current.proPhotoMode) {
          const updated = await setStillCaptureConfig({
            proPhotoMode: false,
          }).catch(() => null);
          if (isMountedRef.current && updated) {
            setStillConfig(updated);
          }
        }
      }

      if (mode === 'VIDEO') {
        const curFlash = flashModeRef.current;
        if (curFlash === 'AUTO' || curFlash === 'ON') {
          setFlashMode('OFF');
          if (isNativeCameraAvailable()) {
            setCameraFlashMode('OFF').catch(() => undefined);
          }
        }
        if (isNativeCameraAvailable()) {
          const [video, audio] = await Promise.all([
            getVideoConfig().catch(() => null),
            getAudioInputs().catch(() => null),
          ]);
          if (isMountedRef.current) {
            if (video) setVideoConfigState(video);
            if (audio) setAudioInputs(audio);
          }
        }
        if (Platform.OS === 'android' && !audioPromptedInVideoRef.current) {
          audioPromptedInVideoRef.current = true;
          const status = await requestAndroidPermission(
            PermissionsAndroid.PERMISSIONS.RECORD_AUDIO,
          );
          if (isMountedRef.current) {
            setAudioPermission(status);
          }
        }
      }
    },
    [
      countdownRemaining,
      isCapturing,
      recordingStatus.isRecording,
      syncProAndVideoRuntimeState,
    ],
  );

  const cycleFlash = useCallback(async () => {
    const nextFlash = cycleFlashMode(
      flashModeRef.current,
      captureModeRef.current,
      activeCapabilitiesRef.current.hasFlashUnit,
    );
    setFlashMode(nextFlash);
    setActionError(null);
    if (!isNativeCameraAvailable()) return;
    try {
      const result = await setCameraFlashMode(nextFlash);
      if (!isMountedRef.current) return;
      setFlashMode(result.activeMode);
      await updateCameraPreferences({ flashMode: result.activeMode }).catch(
        () => undefined,
      );
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(
          err instanceof Error ? err.message : 'Failed to update flash mode',
        );
      }
    }
  }, []);

  const cycleTimer = useCallback(async () => {
    if (recordingStatus.isRecording || countdownRemaining != null) {
      return;
    }
    const nextTimer = cycleTimerSeconds(timerSeconds);
    setTimerSeconds(nextTimer);
    if (isNativeCameraAvailable()) {
      await updateCameraPreferences({ timerSeconds: nextTimer }).catch(
        () => undefined,
      );
    }
  }, [countdownRemaining, recordingStatus.isRecording, timerSeconds]);

  const cycleAspect = useCallback(async () => {
    if (recordingStatus.isRecording || isCapturing) {
      return;
    }
    const nextAspect = cycleAspectRatio(aspectRatioRef.current);
    setAspectRatio(nextAspect);
    setActionError(null);
    if (!isNativeCameraAvailable()) return;
    try {
      await setCameraAspectRatio(nextAspect);
      await updateCameraPreferences({ aspectRatio: nextAspect }).catch(
        () => undefined,
      );
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(
          err instanceof Error ? err.message : 'Failed to change aspect ratio',
        );
      }
    }
  }, [isCapturing, recordingStatus.isRecording]);

  const toggleGrid = useCallback(async () => {
    const next = !gridEnabled;
    setGridEnabled(next);
    if (isNativeCameraAvailable()) {
      await updateCameraPreferences({ gridEnabled: next }).catch(
        () => undefined,
      );
    }
  }, [gridEnabled]);

  const toggleLevel = useCallback(async () => {
    const next = !levelEnabled;
    setLevelEnabled(next);
    if (isNativeCameraAvailable()) {
      await updateCameraPreferences({ levelEnabled: next }).catch(
        () => undefined,
      );
    }
  }, [levelEnabled]);

  const flipCamera = useCallback(async () => {
    if (
      recordingStatus.isRecording ||
      isCapturing ||
      countdownRemaining != null
    ) {
      return;
    }
    const nextFacing: CameraLensFacing =
      lensFacingRef.current === 'BACK' ? 'FRONT' : 'BACK';
    setLensFacing(nextFacing);
    setActiveCameraId(undefined);
    setFocusReticle(null);
    setActionError(null);

    if (!isNativeCameraAvailable()) return;
    await updateCameraPreferences({
      lensFacing: nextFacing,
      clearActiveCameraId: true,
    }).catch(() => undefined);

    await startSessionWithPrefs(
      nextFacing,
      undefined,
      aspectRatioRef.current,
      flashModeRef.current,
      capabilityMatrix,
    );
  }, [
    capabilityMatrix,
    countdownRemaining,
    isCapturing,
    recordingStatus.isRecording,
    startSessionWithPrefs,
  ]);

  const selectLensPreset = useCallback(
    async (preset: LensPresetOption) => {
      if (isCapturing || burstStatusRef.current.isActive || countdownRemaining != null) {
        return;
      }
      setActionError(null);
      const needsSwitch =
        preset.targetCameraId != null &&
        preset.targetCameraId !== activeCameraIdRef.current;

      if (!isNativeCameraAvailable()) {
        setZoomRatio(preset.zoomRatio);
        return;
      }

      try {
        if (needsSwitch && preset.targetCameraId) {
          await startSessionWithPrefs(
            lensFacingRef.current,
            preset.targetCameraId,
            aspectRatioRef.current,
            flashModeRef.current,
            capabilityMatrix,
          );
          await updateCameraPreferences({
            activeCameraId: preset.targetCameraId,
          }).catch(() => undefined);
        }
        const zoomState = await setCameraZoomRatio(preset.zoomRatio, {
          range: activeCapabilitiesRef.current.zoomRange,
        });
        if (isMountedRef.current) {
          setZoomRatio(zoomState.zoomRatio);
        }
        await syncProAndVideoRuntimeState();
      } catch (err) {
        if (isMountedRef.current) {
          setActionError(
            err instanceof Error ? err.message : 'Failed to switch lens',
          );
        }
      }
    },
    [
      capabilityMatrix,
      countdownRemaining,
      isCapturing,
      startSessionWithPrefs,
      syncProAndVideoRuntimeState,
    ],
  );

  const selectManualLensOption = useCallback(
    async (option: ManualLensOption) => {
      if (
        recordingStatus.isRecording ||
        isCapturing ||
        burstStatusRef.current.isActive ||
        countdownRemaining != null
      ) {
        return;
      }
      setActionError(null);
      setFocusReticle(null);

      if (!isNativeCameraAvailable()) {
        setLensFacing(option.lensFacing);
        setActiveCameraId(option.cameraId);
        setZoomRatio(option.zoomRatio);
        return;
      }

      try {
        const status = await selectManualLens({
          cameraId: option.cameraId,
          zoomRatio: option.zoomRatio,
        });
        if (!isMountedRef.current) return;
        setIsPreviewActive(status.isPreviewActive);
        setActiveCameraId(status.activeCameraId ?? option.cameraId);
        setLensFacing(
          status.lensFacing === 'FRONT' || status.lensFacing === 'BACK'
            ? status.lensFacing
            : option.lensFacing,
        );
        setZoomRatio(option.zoomRatio);
        setExposureIndex(0);
        await updateCameraPreferences({
          activeCameraId: option.cameraId,
          lensFacing: option.lensFacing,
        }).catch(() => undefined);
        await syncProAndVideoRuntimeState();
      } catch (err) {
        if (isMountedRef.current) {
          setActionError(
            err instanceof Error ? err.message : 'Failed to switch manual lens',
          );
        }
      }
    },
    [
      countdownRemaining,
      isCapturing,
      recordingStatus.isRecording,
      syncProAndVideoRuntimeState,
    ],
  );

  const handlePinchZoom = useCallback(
    (nextZoomRatio: number, isFinal: boolean) => {
      const clamped = clampZoomRatio(
        nextZoomRatio,
        activeCapabilitiesRef.current.zoomRange,
      );
      isPinchingRef.current = !isFinal;
      setZoomRatio(clamped);

      if (!isNativeCameraAvailable()) {
        return;
      }
      const now = Date.now();
      if (!isFinal && now - lastZoomDispatchMsRef.current < GESTURE_THROTTLE_MS) {
        return;
      }
      lastZoomDispatchMsRef.current = now;
      setCameraZoomRatio(clamped, {
        range: activeCapabilitiesRef.current.zoomRange,
      })
        .then(state => {
          if (isMountedRef.current && isFinal) {
            setZoomRatio(state.zoomRatio);
          }
        })
        .catch(() => undefined);
    },
    [],
  );

  const handleTapToFocus = useCallback(
    async (normalizedX: number, normalizedY: number) => {
      if (!isPreviewActive) {
        return;
      }
      const fixedFocus = activeCapabilitiesRef.current.isFixedFocus;
      setFocusReticle({
        visible: true,
        normalizedX,
        normalizedY,
        state: fixedFocus ? 'FIXED_FOCUS' : 'FOCUSING',
        isFixedFocus: fixedFocus,
        aeMetered: false,
        updatedAtMs: Date.now(),
      });
      scheduleReticleAutoHide();

      if (!isNativeCameraAvailable()) {
        return;
      }
      try {
        const res = await focusCameraAtPoint(normalizedX, normalizedY);
        if (!isMountedRef.current) return;
        setFocusReticle({
          visible: true,
          normalizedX: res.normalizedX ?? normalizedX,
          normalizedY: res.normalizedY ?? normalizedY,
          state: res.state,
          isFixedFocus: res.isFixedFocus,
          aeMetered: res.aeMetered,
          updatedAtMs: Date.now(),
        });
        scheduleReticleAutoHide();
      } catch {
        // Ignore transient cancellation from rapid taps
      }
    },
    [isPreviewActive, scheduleReticleAutoHide],
  );

  const handleChangeExposureIndex = useCallback(
    (index: number, isFinal: boolean) => {
      const caps = activeCapabilitiesRef.current;
      if (!caps.supportsExposureCompensation) {
        return;
      }
      const clamped = clampExposureCompensationIndex(index, caps.evRange);
      setExposureIndex(clamped);
      scheduleReticleAutoHide();

      if (!isNativeCameraAvailable()) {
        return;
      }
      const now = Date.now();
      if (!isFinal && now - lastEvDispatchMsRef.current < GESTURE_THROTTLE_MS) {
        return;
      }
      lastEvDispatchMsRef.current = now;
      setCameraExposureCompensation(clamped, { range: caps.evRange })
        .then(state => {
          if (isMountedRef.current && isFinal) {
            setExposureIndex(state.exposureCompensationIndex);
          }
        })
        .catch(() => undefined);
    },
    [scheduleReticleAutoHide],
  );

  const setReticleInteracting = useCallback(
    (interacting: boolean) => {
      isEvDraggingRef.current = interacting;
      if (interacting) {
        clearReticleTimer();
      } else {
        scheduleReticleAutoHide();
      }
    },
    [clearReticleTimer, scheduleReticleAutoHide],
  );

  const executePhotoCapture = useCallback(async () => {
    if (!isNativeCameraAvailable()) {
      setActionError('NativeCamera TurboModule unavailable.');
      return;
    }
    setIsCapturing(true);
    setActionError(null);
    triggerShutterFlash();
    try {
      const capturedEv = exposureRef.current.exposureCompensationEv;
      const isManualExposure =
        proControlStateRef.current.isoMode === 'MANUAL' ||
        proControlStateRef.current.shutterMode === 'MANUAL';
      const result = await capturePhoto({
        aspectRatio: aspectRatioRef.current,
        flashMode: flashModeRef.current,
        rotationDegrees: orientationRef.current.orientationDegrees,
      });
      if (!isMountedRef.current) return;
      setLatestCapture({
        kind: 'photo',
        capturedAtMs: result.capturedAtMs,
        capturedEv,
        isManualExposure,
        result,
      });
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(
          err instanceof Error ? err.message : 'Photo capture failed',
        );
      }
    } finally {
      if (isMountedRef.current) {
        setIsCapturing(false);
      }
    }
  }, [triggerShutterFlash]);

  const startBurst = useCallback(async () => {
    if (
      !isPreviewActive ||
      captureModeRef.current === 'VIDEO' ||
      !activeCapabilitiesRef.current.supportsBurstCapture ||
      isCapturing ||
      countdownRemaining != null ||
      burstStatusRef.current.isActive
    ) {
      return;
    }
    if (!isNativeCameraAvailable()) {
      setActionError('NativeCamera TurboModule unavailable.');
      return;
    }
    setActionError(null);
    try {
      const status = await startBurstCapture({
        aspectRatio: aspectRatioRef.current,
        flashMode: flashModeRef.current,
        rotationDegrees: orientationRef.current.orientationDegrees,
        format: stillConfigRef.current.format,
        ...(stillConfigRef.current.targetResolution != null
          ? { targetResolution: stillConfigRef.current.targetResolution }
          : {}),
      });
      if (isMountedRef.current) {
        setBurstStatus(status);
      }
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(
          err instanceof Error ? err.message : 'Failed to start burst capture',
        );
      }
    }
  }, [countdownRemaining, isCapturing, isPreviewActive]);

  const stopBurst = useCallback(async () => {
    if (!isNativeCameraAvailable() || !burstStatusRef.current.isActive) {
      return;
    }
    try {
      const result = await stopBurstCapture();
      if (!isMountedRef.current) return;
      setBurstStatus({
        burstId: result.burstId,
        state: result.state,
        cameraId: result.cameraId,
        lensFacing: result.lensFacing,
        captureFormat: result.captureFormat,
        isActive: false,
        framesCaptured: result.framesCaptured,
        framesSaved: result.framesSaved,
        failedFrames: result.failedFrames,
        inFlightCaptures: 0,
        inFlightSaves: 0,
        maxFrames: result.framesRequested || 20,
      });
      const lastItem = result.items[result.items.length - 1];
      if (lastItem) {
        setLatestCapture({
          kind: 'photo',
          capturedAtMs: lastItem.capturedAtMs,
          capturedEv: exposureRef.current.exposureCompensationEv,
          isManualExposure:
            proControlStateRef.current.isoMode === 'MANUAL' ||
            proControlStateRef.current.shutterMode === 'MANUAL',
          result: lastItem,
        });
      }
    } catch (err) {
      if (isMountedRef.current) {
        setBurstStatus(prev => ({ ...prev, isActive: false, state: 'ERROR' }));
        setActionError(
          err instanceof Error ? err.message : 'Failed to stop burst capture',
        );
      }
    }
  }, []);

  const cancelCountdown = useCallback(() => {
    clearCountdownTimer();
    setCountdownRemaining(null);
  }, [clearCountdownTimer]);

  const startOrStopVideoRecording = useCallback(async () => {
    if (!isNativeCameraAvailable()) {
      setActionError('NativeCamera TurboModule unavailable.');
      return;
    }
    setActionError(null);

    if (recordingStatus.isRecording) {
      try {
        const result = await stopVideoRecording();
        if (!isMountedRef.current) return;
        recordingTickAnchorRef.current = null;
        setRecordingStatus(DEFAULT_RECORDING_STATUS);
        setDisplayRecordingDurationMs(0);
        setLatestCapture({
          kind: 'video',
          capturedAtMs: result.recordedAtMs,
          result,
        });
      } catch (err) {
        if (isMountedRef.current) {
          setActionError(
            err instanceof Error ? err.message : 'Failed to stop recording',
          );
        }
      }
      return;
    }

    try {
      const enableAudio = audioPermissionRef.current === 'granted';
      const selectedAudioId = videoConfigRef.current.audioInputId;
      const status = await startVideoRecording({
        enableAudio,
        rotationDegrees: orientationRef.current.orientationDegrees,
        ...(selectedAudioId && selectedAudioId !== 'auto'
          ? { audioInputId: selectedAudioId }
          : {}),
      });
      if (!isMountedRef.current) return;
      setRecordingStatus(status);
      setDisplayRecordingDurationMs(status.elapsedDurationMs);
      if (status.state === 'RECORDING' || status.state === 'STARTING') {
        recordingTickAnchorRef.current = {
          baseDurationMs: status.elapsedDurationMs,
          anchorMs: Date.now(),
        };
      }
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(
          err instanceof Error ? err.message : 'Failed to start recording',
        );
      }
    }
  }, [recordingStatus.isRecording]);

  const triggerPrimaryCapture = useCallback(async () => {
    if (captureModeRef.current === 'VIDEO') {
      await startOrStopVideoRecording();
      return;
    }
    if (countdownRemaining != null) {
      cancelCountdown();
      return;
    }
    if (isCapturing) {
      return;
    }
    if (timerSeconds > 0) {
      let remaining: number = timerSeconds;
      setCountdownRemaining(remaining);
      clearCountdownTimer();
      countdownTimerRef.current = setInterval(() => {
        if (!isMountedRef.current) {
          clearCountdownTimer();
          return;
        }
        remaining -= 1;
        if (remaining <= 0) {
          clearCountdownTimer();
          setCountdownRemaining(null);
          executePhotoCapture();
        } else {
          setCountdownRemaining(remaining);
        }
      }, 1000);
      return;
    }
    await executePhotoCapture();
  }, [
    cancelCountdown,
    clearCountdownTimer,
    countdownRemaining,
    executePhotoCapture,
    isCapturing,
    startOrStopVideoRecording,
    timerSeconds,
  ]);

  const togglePauseResumeRecording = useCallback(async () => {
    if (!isNativeCameraAvailable() || !recordingStatus.isRecording) {
      return;
    }
    setActionError(null);
    try {
      const status = recordingStatus.isPaused
        ? await resumeVideoRecording()
        : await pauseVideoRecording();
      if (!isMountedRef.current) return;
      setRecordingStatus(status);
      setDisplayRecordingDurationMs(status.elapsedDurationMs);
      if (status.isPaused) {
        recordingTickAnchorRef.current = null;
      } else {
        recordingTickAnchorRef.current = {
          baseDurationMs: status.elapsedDurationMs,
          anchorMs: Date.now(),
        };
      }
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(
          err instanceof Error
            ? err.message
            : 'Failed to pause/resume recording',
        );
      }
    }
  }, [recordingStatus.isPaused, recordingStatus.isRecording]);

  const updateProControls = useCallback(
    async (patch: ProControlsPatch, isFinal = true) => {
      const caps = activeCapabilitiesRef.current;
      const safePatch: ProControlsPatch = {};

      if (caps.supportsManualSensor) {
        if (patch.isoMode !== undefined) safePatch.isoMode = patch.isoMode;
        if (patch.manualIso !== undefined) {
          safePatch.manualIso = clampIso(patch.manualIso, caps.isoRange);
          safePatch.isoMode = patch.isoMode ?? 'MANUAL';
        }
        if (patch.shutterMode !== undefined) {
          safePatch.shutterMode = patch.shutterMode;
        }
        if (patch.manualShutterSpeedNs !== undefined) {
          safePatch.manualShutterSpeedNs = clampShutterSpeedNs(
            patch.manualShutterSpeedNs,
            caps.exposureTimeRangeNs,
          );
          safePatch.shutterMode = patch.shutterMode ?? 'MANUAL';
        }
      }

      if (caps.supportsManualFocus) {
        if (patch.focusMode !== undefined) safePatch.focusMode = patch.focusMode;
        if (patch.manualFocusDistanceDiopters !== undefined) {
          safePatch.manualFocusDistanceDiopters = clampFocusDistanceDiopters(
            patch.manualFocusDistanceDiopters,
            caps.minimumFocusDistanceDiopters,
          );
          safePatch.focusMode = patch.focusMode ?? 'MANUAL';
        }
      } else if (patch.focusMode === 'AUTO') {
        safePatch.focusMode = 'AUTO';
      }

      if (patch.wbMode !== undefined) {
        if (patch.wbMode === 'MANUAL' && !caps.supportsManualWhiteBalance) {
          safePatch.wbMode = 'AUTO';
        } else {
          safePatch.wbMode = patch.wbMode;
        }
      }
      if (
        patch.colorTemperatureKelvin !== undefined &&
        caps.supportsManualWhiteBalance
      ) {
        safePatch.colorTemperatureKelvin = clampColorTemperatureKelvin(
          patch.colorTemperatureKelvin,
          caps.colorTemperatureRange,
        );
        safePatch.wbMode = patch.wbMode ?? 'MANUAL';
      }

      if (patch.afLocked !== undefined && caps.supportsAfLock) {
        safePatch.afLocked = patch.afLocked;
      }
      if (patch.aeLocked !== undefined && caps.supportsAeLock) {
        safePatch.aeLocked = patch.aeLocked;
      }

      setProControlState(prev => ({
        ...prev,
        ...safePatch,
      }));

      if (!isNativeCameraAvailable() || !isPreviewActive) {
        return;
      }

      const now = Date.now();
      if (!isFinal && now - lastProDispatchMsRef.current < GESTURE_THROTTLE_MS) {
        return;
      }
      lastProDispatchMsRef.current = now;

      try {
        const next = await setProControls(safePatch);
        if (isMountedRef.current && isFinal) {
          setProControlState(next);
        }
      } catch (err) {
        if (isMountedRef.current && isFinal) {
          setActionError(
            err instanceof Error ? err.message : 'Failed to update Pro controls',
          );
        }
      }
    },
    [isPreviewActive],
  );

  const resetProControlsToAuto = useCallback(async () => {
    setActionError(null);
    if (!isNativeCameraAvailable()) {
      setProControlState(prev => ({
        ...prev,
        isoMode: 'AUTO',
        manualIso: undefined,
        shutterMode: 'AUTO',
        manualShutterSpeedNs: undefined,
        focusMode: 'AUTO',
        manualFocusDistanceDiopters: undefined,
        wbMode: 'AUTO',
        colorTemperatureKelvin: undefined,
        afLocked: false,
        aeLocked: false,
      }));
      return;
    }
    try {
      const next = await resetProControls();
      if (isMountedRef.current) {
        setProControlState(next);
      }
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(
          err instanceof Error ? err.message : 'Failed to reset Pro controls',
        );
      }
    }
  }, []);

  const toggleAfLock = useCallback(async () => {
    if (!activeCapabilitiesRef.current.supportsAfLock) {
      return;
    }
    await updateProControls({ afLocked: !proControlStateRef.current.afLocked });
  }, [updateProControls]);

  const toggleAeLock = useCallback(async () => {
    if (!activeCapabilitiesRef.current.supportsAeLock) {
      return;
    }
    await updateProControls({ aeLocked: !proControlStateRef.current.aeLocked });
  }, [updateProControls]);

  const updateStillConfig = useCallback(
    async (patch: StillCaptureConfigPatch) => {
      setActionError(null);
      if (patch.aspectRatio != null) {
        setAspectRatio(patch.aspectRatio);
      }
      if (!isNativeCameraAvailable()) {
        setStillConfig(prev => ({
          ...prev,
          ...(patch.format !== undefined ? { format: patch.format } : {}),
          ...(patch.proPhotoMode !== undefined
            ? { proPhotoMode: patch.proPhotoMode }
            : {}),
          ...(patch.fullResolution !== undefined
            ? { fullResolution: patch.fullResolution }
            : {}),
          ...(patch.clearTargetResolution
            ? { targetResolution: undefined }
            : patch.targetResolution !== undefined
              ? { targetResolution: patch.targetResolution }
              : {}),
          ...(patch.aspectRatio !== undefined
            ? { aspectRatio: patch.aspectRatio }
            : {}),
        }));
        return;
      }
      try {
        const next = await setStillCaptureConfig(patch);
        if (isMountedRef.current) {
          setStillConfig(next);
          setAspectRatio(next.aspectRatio);
        }
      } catch (err) {
        if (isMountedRef.current) {
          setActionError(
            err instanceof Error
              ? err.message
              : 'Failed to update still capture configuration',
          );
        }
      }
    },
    [],
  );

  const updateMonitoringConfig = useCallback(
    async (patch: MonitoringConfigPatch) => {
      setActionError(null);
      const clampedPatch: MonitoringConfigPatch = {
        ...patch,
        ...(patch.focusPeakingSensitivity !== undefined
          ? {
              focusPeakingSensitivity: clampFocusPeakingSensitivity(
                patch.focusPeakingSensitivity,
              ),
            }
          : {}),
        ...(patch.zebraThreshold !== undefined
          ? { zebraThreshold: clampZebraThreshold(patch.zebraThreshold) }
          : {}),
      };
      if (clampedPatch.histogramEnabled === false) {
        setHistogram(null);
      }
      if (!isNativeCameraAvailable()) {
        setMonitoringStatus(prev => ({
          ...prev,
          ...clampedPatch,
          focusPeakingActive:
            (clampedPatch.focusPeakingEnabled ?? prev.focusPeakingEnabled) &&
            !prev.isFixedFocus,
        }));
        return;
      }
      try {
        const next = await setMonitoringConfig(clampedPatch);
        if (isMountedRef.current) {
          setMonitoringStatus(next);
          if (!next.histogramEnabled) {
            setHistogram(null);
          }
        }
      } catch (err) {
        if (isMountedRef.current) {
          setActionError(
            err instanceof Error
              ? err.message
              : 'Failed to update monitoring configuration',
          );
        }
      }
    },
    [],
  );

  const toggleHistogram = useCallback(async () => {
    await updateMonitoringConfig({
      histogramEnabled: !monitoringStatusRef.current.histogramEnabled,
    });
  }, [updateMonitoringConfig]);

  const toggleRgbHistogram = useCallback(async () => {
    await updateMonitoringConfig({
      histogramEnabled: true,
      rgbHistogramEnabled: !monitoringStatusRef.current.rgbHistogramEnabled,
    });
  }, [updateMonitoringConfig]);

  const toggleFocusPeaking = useCallback(async () => {
    if (activeCapabilitiesRef.current.isFixedFocus) {
      return;
    }
    await updateMonitoringConfig({
      focusPeakingEnabled: !monitoringStatusRef.current.focusPeakingEnabled,
    });
  }, [updateMonitoringConfig]);

  const toggleZebra = useCallback(async () => {
    await updateMonitoringConfig({
      zebraEnabled: !monitoringStatusRef.current.zebraEnabled,
    });
  }, [updateMonitoringConfig]);

  const updateVideoConfig = useCallback(async (patch: VideoConfigPatch) => {
    setActionError(null);
    if (!isNativeCameraAvailable()) {
      setVideoConfigState(prev => ({ ...prev, ...patch }));
      return;
    }
    try {
      const next = await setVideoConfig(patch);
      if (isMountedRef.current) {
        setVideoConfigState(next);
      }
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(
          err instanceof Error ? err.message : 'Failed to update video settings',
        );
      }
    }
  }, []);

  const resetVideoSettings = useCallback(async () => {
    setActionError(null);
    if (!isNativeCameraAvailable()) {
      setVideoConfigState(DEFAULT_VIDEO_CONFIG);
      return;
    }
    try {
      const next = await resetVideoConfig();
      if (isMountedRef.current) {
        setVideoConfigState(next);
      }
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(
          err instanceof Error ? err.message : 'Failed to reset video settings',
        );
      }
    }
  }, []);

  const selectAudioInput = useCallback(async (inputId: string) => {
    setActionError(null);
    if (!isNativeCameraAvailable()) {
      setVideoConfigState(prev => ({ ...prev, audioInputId: inputId }));
      return;
    }
    try {
      const [snapshot, nextVideo] = await Promise.all([
        setPreferredAudioInput(inputId),
        setVideoConfig({ audioInputId: inputId }),
      ]);
      if (isMountedRef.current) {
        setAudioInputs(snapshot);
        setVideoConfigState(nextVideo);
      }
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(
          err instanceof Error ? err.message : 'Failed to select audio input',
        );
      }
    }
  }, []);

  const saveCurrentPreset = useCallback(async (name: string) => {
    const trimmed = name.trim();
    if (!trimmed) {
      return;
    }
    setActionError(null);
    if (!isNativeCameraAvailable()) {
      return;
    }
    try {
      const created = await saveCurrentAsProPreset(trimmed);
      if (isMountedRef.current) {
        setPresets(prev => {
          const filtered = prev.filter(p => p.id !== created.id);
          return [created, ...filtered];
        });
      }
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(
          err instanceof Error ? err.message : 'Failed to save preset',
        );
      }
    }
  }, []);

  const applyPreset = useCallback(async (presetId: string) => {
    setActionError(null);
    if (!isNativeCameraAvailable()) {
      return;
    }
    try {
      const result = await applyProPreset(presetId);
      if (!isMountedRef.current) return;
      setProControlState(result.proControls);
      setStillConfig(result.stillConfig);
      setVideoConfigState(result.videoConfig);
      setAspectRatio(result.stillConfig.aspectRatio);
      const cam = result.preset.cameraSettings;
      if (cam.cameraId) {
        setActiveCameraId(cam.cameraId);
      }
      if (cam.lensFacing === 'FRONT' || cam.lensFacing === 'BACK') {
        setLensFacing(cam.lensFacing);
      }
      if (cam.zoomRatio != null) {
        setZoomRatio(cam.zoomRatio);
      }
      setExposureIndex(cam.exposureCompensationIndex);
      if (cam.proPhotoMode && captureModeRef.current === 'PHOTO') {
        setCaptureMode('PRO');
      }
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(
          err instanceof Error ? err.message : 'Failed to apply preset',
        );
      }
    }
  }, []);

  const renamePreset = useCallback(async (presetId: string, newName: string) => {
    const trimmed = newName.trim();
    if (!trimmed || !isNativeCameraAvailable()) {
      return;
    }
    setActionError(null);
    try {
      const updated = await renameProPreset(presetId, trimmed);
      if (isMountedRef.current) {
        setPresets(prev => prev.map(p => (p.id === updated.id ? updated : p)));
      }
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(
          err instanceof Error ? err.message : 'Failed to rename preset',
        );
      }
    }
  }, []);

  const deletePreset = useCallback(async (presetId: string) => {
    if (!isNativeCameraAvailable()) {
      return;
    }
    setActionError(null);
    try {
      const removed = await deleteProPreset(presetId);
      if (isMountedRef.current && removed) {
        setPresets(prev => prev.filter(p => p.id !== presetId));
      }
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(
          err instanceof Error ? err.message : 'Failed to delete preset',
        );
      }
    }
  }, []);

  return {
    nativeAvailable,
    cameraPermission,
    audioPermission,
    capabilityMatrix,
    activeCapabilities,
    lensPresets,
    activePresetId,
    manualLensOptions,
    activeManualLensId,
    captureMode,
    lensFacing,
    activeCameraId,
    isPreviewActive,
    sessionState,
    cameraError,
    actionError,
    aspectRatio,
    timerSeconds,
    flashMode,
    gridEnabled,
    levelEnabled,
    zoomRatio,
    exposure,
    focusReticle,
    countdownRemaining,
    isCapturing,
    shutterFlashVisible,
    recordingStatus,
    displayRecordingDurationMs,
    latestCapture,
    orientation,
    proControlState,
    proTelemetry,
    activeProDial,
    stillConfig,
    supportedStillResolutions,
    burstStatus,
    monitoringStatus,
    histogram,
    videoConfig,
    audioInputs,
    presets,
    requestCameraPermission,
    requestAudioPermission,
    openAppSettings,
    retryPreview,
    clearActionError,
    selectCaptureMode,
    cycleFlash,
    cycleTimer,
    cycleAspect,
    toggleGrid,
    toggleLevel,
    flipCamera,
    selectLensPreset,
    selectManualLensOption,
    handlePinchZoom,
    handleTapToFocus,
    handleChangeExposureIndex,
    setReticleInteracting,
    triggerPrimaryCapture,
    startBurst,
    stopBurst,
    cancelCountdown,
    togglePauseResumeRecording,
    setActiveProDial,
    updateProControls,
    resetProControlsToAuto,
    toggleAfLock,
    toggleAeLock,
    updateStillConfig,
    updateMonitoringConfig,
    toggleHistogram,
    toggleRgbHistogram,
    toggleFocusPeaking,
    toggleZebra,
    updateVideoConfig,
    resetVideoSettings,
    selectAudioInput,
    saveCurrentPreset,
    applyPreset,
    renamePreset,
    deletePreset,
  };
}
