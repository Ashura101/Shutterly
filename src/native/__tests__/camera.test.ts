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
  cancelCameraFocus,
  capturePhoto,
  captureSmokePhoto,
  clampColorTemperatureKelvin,
  clampExposureCompensationIndex,
  clampFocusDistanceDiopters,
  clampFocusPeakingSensitivity,
  clampFocusPoint,
  clampIso,
  clampLinearZoom,
  clampShutterSpeedNs,
  clampZebraThreshold,
  clampZoomRatio,
  deleteProPreset,
  focusCameraAtPoint,
  getAudioInputs,
  getBurstCaptureStatus,
  getCameraCapabilities,
  getCameraPreferences,
  getMonitoringConfig,
  getProControlState,
  getProPresets,
  getStillCaptureConfig,
  getSupportedStillResolutions,
  getVideoConfig,
  getVideoRecordingStatus,
  isNativeCameraAvailable,
  normalizeCameraCapabilityMatrix,
  normalizeHistogramUpdatedEvent,
  normalizeMonitoringStatus,
  pauseVideoRecording,
  renameProPreset,
  resetMonitoringConfig,
  resetProControls,
  resetVideoConfig,
  resumeVideoRecording,
  saveCurrentAsProPreset,
  saveProPreset,
  selectManualLens,
  setCameraAspectRatio,
  setCameraExposureCompensation,
  setCameraFlashMode,
  setCameraLinearZoom,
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
} from '../camera';
import { NativeBridgeUnavailableError } from '../diagnostics';
import type {
  AudioInputsSnapshotPayload,
  BurstCaptureEventPayload,
  CameraCapabilityMatrixPayload,
  CameraStateChangedEventPayload,
  DeviceOrientationEventPayload,
  FocusStateChangedEventPayload,
  HistogramUpdatedEventPayload,
  ProTelemetryEventPayload,
  ShutterEventPayload,
  Spec as NativeCameraSpec,
  VideoRecordingEventPayload,
  ZoomChangedEventPayload,
} from '../specs/NativeCamera';

function createSampleMatrixPayload(): CameraCapabilityMatrixPayload {
  return {
    generatedAtMs: 1700000000000,
    deviceManufacturer: ' samsung ',
    deviceModel: ' SM-S931B ',
    sdkInt: 35.9,
    logicalCameraIdCount: 2.2,
    totalEnumeratedCameraCount: 4,
    cameraXAvailable: true,
    cameraXExtensionsAvailable: true,
    cameras: [
      {
        cameraId: ' 0 ',
        listedInCameraIdList: true,
        isPhysicalOnly: false,
        parentLogicalIds: [],
        lensFacing: ' BACK ',
        hardwareLevel: ' LEVEL_3 ',
        isLogicalMultiCamera: true,
        physicalCameraIds: ['2', '5'],
        sensorOrientation: 90,
        focalLengthsMm: [5.4],
        aperturesFNumber: [1.8],
        capabilities: ['BACKWARD_COMPATIBLE', 'RAW', 'MANUAL_SENSOR'],
        supportsRaw: true,
        supportsManualSensor: true,
        supportsManualPostProcessing: true,
        supportsReadSensorSettings: true,
        supportsBurstCapture: true,
        supportsTenBitDynamicRange: true,
        supportsUltraHighResolution: true,
        streamCapabilities: [],
        maxResolutionStreamCapabilities: [],
        manualSensor: {
          isoRange: { min: 50, max: 3200 },
          exposureTimeRangeNs: { min: 100000, max: 30000000000 },
          focusDistanceCalibration: 'APPROXIMATE',
          aeModes: ['ON'],
          afModes: ['CONTINUOUS_PICTURE'],
          awbModes: ['AUTO'],
          opticalStabilizationModes: ['ON'],
          videoStabilizationModes: ['ON'],
        },
        cameraXExtensions: [{ mode: 'NIGHT', modeCode: 4, supported: true }],
      },
    ],
  };
}

function createFakeSpec(
  overrides: Partial<NativeCameraSpec> = {},
): NativeCameraSpec {
  return {
    getCameraCapabilities: jest
      .fn()
      .mockResolvedValue(createSampleMatrixPayload()),
    startPreview: jest.fn().mockResolvedValue({
      isPreviewActive: true,
      activeCameraId: '0',
      lensFacing: 'BACK',
      hasAttachedSurface: true,
      hasBoundImageCapture: true,
      sessionState: 'PREVIEWING',
    }),
    stopPreview: jest.fn().mockResolvedValue({
      isPreviewActive: false,
      hasAttachedSurface: true,
      hasBoundImageCapture: false,
      sessionState: 'IDLE',
    }),
    captureSmokePhoto: jest.fn().mockResolvedValue({
      filePath: '/data/cache/smoke.jpg',
      fileSizeBytes: 512000,
      width: 4000,
      height: 3000,
      captureDurationMs: 220,
      cameraId: '0',
    }),
    setZoomRatio: jest.fn().mockResolvedValue({
      cameraId: '0',
      zoomRatio: 3.0,
      linearZoom: 0.255,
      minZoomRatio: 0.6,
      maxZoomRatio: 10.0,
      isFixedFocus: false,
    }),
    setLinearZoom: jest.fn().mockResolvedValue({
      cameraId: '0',
      zoomRatio: 5.3,
      linearZoom: 0.5,
      minZoomRatio: 0.6,
      maxZoomRatio: 10.0,
      isFixedFocus: false,
    }),
    focusAtPoint: jest.fn().mockResolvedValue({
      cameraId: '0',
      state: 'LOCKED',
      normalizedX: 0.5,
      normalizedY: 0.5,
      isFixedFocus: false,
      isFocusSuccessful: true,
      aeMetered: true,
    }),
    cancelFocusAndMetering: jest.fn().mockResolvedValue({
      cameraId: '0',
      state: 'IDLE',
      isFixedFocus: false,
      aeMetered: false,
    }),
    setExposureCompensationIndex: jest.fn().mockResolvedValue({
      cameraId: '0',
      exposureCompensationIndex: -5,
      minIndex: -20,
      maxIndex: 20,
      stepEv: 0.1,
      exposureCompensationEv: -0.5,
      isSupported: true,
    }),
    setFlashMode: jest.fn().mockResolvedValue({
      cameraId: '0',
      requestedMode: 'TORCH',
      activeMode: 'TORCH',
      hasFlashUnit: true,
      isTorchEnabled: true,
    }),
    setAspectRatio: jest.fn().mockResolvedValue({
      isPreviewActive: true,
      activeCameraId: '0',
      lensFacing: 'BACK',
      hasAttachedSurface: true,
      hasBoundImageCapture: true,
      sessionState: 'PREVIEWING',
    }),
    capturePhoto: jest.fn().mockResolvedValue({
      mediaUri: 'content://media/external/images/media/42',
      thumbnailUri: 'file:///cache/thumbnails/SHT_42_thumb.jpg',
      thumbnailWidth: 360,
      thumbnailHeight: 270,
      displayName: ' SHT_42.jpg ',
      relativePath: 'Pictures/Shutterly',
      fileSizeBytes: 2048000,
      width: 4080,
      height: 3060,
      captureDurationMs: 310,
      capturedAtMs: 1765539679000,
      cameraId: ' 0 ',
      lensFacing: 'back',
      aspectRatio: '1:1',
      flashMode: 'auto',
      exif: {
        orientation: 6,
        rotationDegrees: 90,
        dateTimeOriginal: '2025:12:12 11:41:19',
        focalLengthMm: 5.4,
        apertureFNumber: 1.8,
        iso: 100.4,
        exposureTimeSec: 0.01,
        make: 'samsung',
        model: 'SM-S931B',
      },
    }),
    getCameraPreferences: jest.fn().mockResolvedValue({
      activeCameraId: ' 0 ',
      lensFacing: 'back',
      aspectRatio: '16:9',
      timerSeconds: 3,
      flashMode: 'auto',
      gridEnabled: true,
      levelEnabled: false,
    }),
    updateCameraPreferences: jest.fn().mockResolvedValue({
      activeCameraId: '2',
      lensFacing: 'BACK',
      aspectRatio: '1:1',
      timerSeconds: 10,
      flashMode: 'ON',
      gridEnabled: true,
      levelEnabled: true,
    }),
    onCameraStateChanged: jest.fn().mockReturnValue({ remove: jest.fn() }),
    onFocusStateChanged: jest.fn().mockReturnValue({ remove: jest.fn() }),
    onZoomChanged: jest.fn().mockReturnValue({ remove: jest.fn() }),
    onShutter: jest.fn().mockReturnValue({ remove: jest.fn() }),
    startRecording: jest.fn().mockResolvedValue({
      state: 'starting',
      cameraId: ' 0 ',
      lensFacing: 'back',
      isRecording: true,
      isPaused: false,
      hasAudio: false,
      audioPermissionGranted: false,
      mutedFallback: true,
      elapsedDurationMs: 0,
      bytesWritten: 0,
    }),
    pauseRecording: jest.fn().mockResolvedValue({
      state: 'paused',
      cameraId: '0',
      lensFacing: 'BACK',
      isRecording: true,
      isPaused: true,
      hasAudio: false,
      audioPermissionGranted: false,
      mutedFallback: true,
      elapsedDurationMs: 1200.9,
      bytesWritten: 400000,
    }),
    resumeRecording: jest.fn().mockResolvedValue({
      state: 'recording',
      cameraId: '0',
      lensFacing: 'BACK',
      isRecording: true,
      isPaused: false,
      hasAudio: false,
      audioPermissionGranted: false,
      mutedFallback: true,
      elapsedDurationMs: 1250,
      bytesWritten: 420000,
    }),
    stopRecording: jest.fn().mockResolvedValue({
      mediaUri: 'content://media/external/video/media/77',
      thumbnailUri: 'file:///cache/thumbnails/SHT_77_thumb.jpg',
      thumbnailWidth: 360,
      thumbnailHeight: 202,
      displayName: ' SHT_77.mp4 ',
      relativePath: 'Movies/Shutterly',
      fileSizeBytes: 2500000,
      width: 1920,
      height: 1080,
      durationMs: 3500.4,
      hasAudio: false,
      audioPermissionGranted: false,
      mutedFallback: true,
      recordedAtMs: 1765539679000,
      cameraId: ' 0 ',
      lensFacing: 'back',
    }),
    getRecordingStatus: jest.fn().mockResolvedValue({
      state: 'idle',
      isRecording: false,
      isPaused: false,
      hasAudio: false,
      audioPermissionGranted: true,
      mutedFallback: false,
      elapsedDurationMs: -10,
      bytesWritten: -5,
    }),
    onVideoRecordingEvent: jest.fn().mockReturnValue({ remove: jest.fn() }),
    startOrientationUpdates: jest.fn().mockResolvedValue(true),
    stopOrientationUpdates: jest.fn().mockResolvedValue(undefined),
    onDeviceOrientationChanged: jest.fn().mockReturnValue({ remove: jest.fn() }),
    getProControlState: jest.fn().mockResolvedValue({
      cameraId: '0',
      isoMode: 'AUTO',
      shutterMode: 'AUTO',
      focusMode: 'AUTO',
      wbMode: 'AUTO',
      afLocked: false,
      aeLocked: false,
      isFixedFocus: false,
      isManualSensorSupported: true,
      isManualFocusSupported: true,
      isManualWhiteBalanceSupported: true,
      isAfLockSupported: true,
      isAeLockSupported: true,
      activePhysicalCameraId: '5',
    }),
    setProControls: jest.fn().mockResolvedValue({
      cameraId: '0',
      isoMode: 'MANUAL',
      manualIso: 400,
      shutterMode: 'MANUAL',
      manualShutterSpeedNs: 10000000,
      focusMode: 'MANUAL',
      manualFocusDistanceDiopters: 2.5,
      wbMode: 'MANUAL',
      colorTemperatureKelvin: 5200,
      afLocked: false,
      aeLocked: true,
      isFixedFocus: false,
      isManualSensorSupported: true,
      isManualFocusSupported: true,
      isManualWhiteBalanceSupported: true,
      isAfLockSupported: true,
      isAeLockSupported: true,
      activePhysicalCameraId: '5',
    }),
    resetProControls: jest.fn().mockResolvedValue({
      cameraId: '0',
      isoMode: 'AUTO',
      shutterMode: 'AUTO',
      focusMode: 'AUTO',
      wbMode: 'AUTO',
      afLocked: false,
      aeLocked: false,
      isFixedFocus: false,
      isManualSensorSupported: true,
      isManualFocusSupported: true,
      isManualWhiteBalanceSupported: true,
      isAfLockSupported: true,
      isAeLockSupported: true,
      activePhysicalCameraId: '5',
    }),
    selectManualLens: jest.fn().mockResolvedValue({
      isPreviewActive: true,
      activeCameraId: '0',
      lensFacing: 'BACK',
      hasAttachedSurface: true,
      hasBoundImageCapture: true,
      sessionState: 'PREVIEWING',
    }),
    onProTelemetryChanged: jest.fn().mockReturnValue({ remove: jest.fn() }),
    getStillCaptureConfig: jest.fn().mockResolvedValue({
      format: 'JPEG',
      proPhotoMode: false,
      fullResolution: false,
      aspectRatio: '4:3',
      requiresFullResStillBinding: false,
    }),
    setStillCaptureConfig: jest.fn().mockResolvedValue({
      format: 'JPEG_RAW',
      proPhotoMode: true,
      fullResolution: true,
      targetResolution: { width: 4080, height: 3060, megapixels: 12.48 },
      aspectRatio: '4:3',
      requiresFullResStillBinding: true,
    }),
    startBurstCapture: jest.fn().mockResolvedValue({
      burstId: 'burst_1',
      state: 'CAPTURING',
      cameraId: '0',
      lensFacing: 'BACK',
      captureFormat: 'JPEG',
      isActive: true,
      framesCaptured: 0,
      framesSaved: 0,
      failedFrames: 0,
      inFlightCaptures: 0,
      inFlightSaves: 0,
      maxFrames: 10,
    }),
    stopBurstCapture: jest.fn().mockResolvedValue({
      burstId: 'burst_1',
      state: 'COMPLETED',
      cameraId: '0',
      lensFacing: 'BACK',
      captureFormat: 'JPEG',
      framesRequested: 10,
      framesCaptured: 5,
      framesSaved: 5,
      failedFrames: 0,
      durationMs: 420,
      items: [],
    }),
    getBurstCaptureStatus: jest.fn().mockResolvedValue({
      state: 'IDLE',
      captureFormat: 'JPEG',
      isActive: false,
      framesCaptured: 0,
      framesSaved: 0,
      failedFrames: 0,
      inFlightCaptures: 0,
      inFlightSaves: 0,
      maxFrames: 20,
    }),
    onBurstCaptureEvent: jest.fn().mockReturnValue({ remove: jest.fn() }),
    getMonitoringConfig: jest.fn().mockResolvedValue({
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
    }),
    setMonitoringConfig: jest.fn().mockResolvedValue({
      histogramEnabled: true,
      rgbHistogramEnabled: true,
      focusPeakingEnabled: true,
      focusPeakingActive: true,
      focusPeakingColor: 'CYAN',
      focusPeakingSensitivity: 0.8,
      zebraEnabled: true,
      zebraThreshold: 0.9,
      isAnalyzerAttached: true,
      isFixedFocus: false,
    }),
    resetMonitoringConfig: jest.fn().mockResolvedValue({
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
    }),
    onHistogramUpdated: jest.fn().mockReturnValue({ remove: jest.fn() }),
    getVideoConfig: jest.fn().mockResolvedValue({
      cameraId: '0',
      resolution: '4K',
      fps: 30,
      stabilizationMode: 'EIS',
      codec: 'H264',
      bitrateTier: 'STANDARD',
      targetBitrateBps: 45000000,
      hdrMode: 'SDR',
      audioInputId: 'auto',
      supportedResolutions: ['720P', '1080P', '4K'],
      supportedFrameRates: [24, 30, 60],
      supportedStabilizationModes: ['OFF', 'EIS', 'OIS', 'OIS_EIS'],
      supportedCodecs: ['H264', 'HEVC'],
      supportedHdrModes: ['SDR', 'HLG10'],
    }),
    setVideoConfig: jest.fn().mockResolvedValue({
      cameraId: '0',
      resolution: '4K',
      fps: 60,
      stabilizationMode: 'OIS_EIS',
      codec: 'HEVC',
      bitrateTier: 'HIGH',
      targetBitrateBps: 74587500,
      hdrMode: 'HLG10',
      audioInputId: 'device_42',
      supportedResolutions: ['720P', '1080P', '4K'],
      supportedFrameRates: [24, 30, 60],
      supportedStabilizationModes: ['OFF', 'EIS', 'OIS', 'OIS_EIS'],
      supportedCodecs: ['H264', 'HEVC'],
      supportedHdrModes: ['SDR', 'HLG10'],
    }),
    resetVideoConfig: jest.fn().mockResolvedValue({
      cameraId: '0',
      resolution: '4K',
      fps: 30,
      stabilizationMode: 'EIS',
      codec: 'H264',
      bitrateTier: 'STANDARD',
      targetBitrateBps: 45000000,
      hdrMode: 'SDR',
      audioInputId: 'auto',
      supportedResolutions: ['720P', '1080P', '4K'],
      supportedFrameRates: [24, 30, 60],
      supportedStabilizationModes: ['OFF', 'EIS', 'OIS', 'OIS_EIS'],
      supportedCodecs: ['H264', 'HEVC'],
      supportedHdrModes: ['SDR', 'HLG10'],
    }),
    getAudioInputs: jest.fn().mockResolvedValue({
      devices: [
        {
          id: 'builtin',
          deviceId: 1,
          name: 'Built-in Mic',
          type: 'BUILTIN',
          isExternal: false,
          isDefault: true,
          sampleRates: [48000],
          channelCounts: [2],
        },
      ],
      selectedInputId: 'auto',
      activeInputId: 'builtin',
      activeInputType: 'BUILTIN',
      activeInputName: 'Built-in Mic',
      hasExternalMic: false,
      fallbackToBuiltin: false,
      timestampMs: 100,
    }),
    setPreferredAudioInput: jest.fn().mockResolvedValue({
      devices: [
        {
          id: 'device_42',
          deviceId: 42,
          name: 'USB-C Mic',
          type: 'USB',
          isExternal: true,
          isDefault: false,
          sampleRates: [48000],
          channelCounts: [1],
        },
      ],
      selectedInputId: 'device_42',
      activeInputId: 'device_42',
      activeInputType: 'USB',
      activeInputName: 'USB-C Mic',
      hasExternalMic: true,
      fallbackToBuiltin: false,
      timestampMs: 200,
    }),
    onAudioInputsChanged: jest.fn().mockReturnValue({ remove: jest.fn() }),
    getProPresets: jest.fn().mockResolvedValue([
      {
        id: 'preset_1',
        name: 'Cinema 4K',
        createdAtMs: 100,
        updatedAtMs: 200,
        cameraSettings: {
          cameraId: '0',
          lensFacing: 'BACK',
          zoomRatio: 1.0,
          aspectRatio: '4:3',
          captureFormat: 'JPEG_RAW',
          proPhotoMode: true,
          fullResolution: true,
          isoMode: 'MANUAL',
          manualIso: 200,
          shutterMode: 'AUTO',
          focusMode: 'AUTO',
          wbMode: 'AUTO',
          exposureCompensationIndex: 0,
        },
        videoSettings: {
          resolution: '4K',
          fps: 24,
          stabilizationMode: 'OIS_EIS',
          codec: 'HEVC',
          bitrateTier: 'PRO',
          hdrMode: 'HLG10',
          audioInputId: 'auto',
        },
      },
    ]),
    saveProPreset: jest.fn().mockResolvedValue({
      id: 'preset_2',
      name: 'Night Raw',
      createdAtMs: 300,
      updatedAtMs: 300,
      cameraSettings: {
        lensFacing: 'BACK',
        aspectRatio: '4:3',
        captureFormat: 'RAW',
        proPhotoMode: true,
        fullResolution: true,
        isoMode: 'AUTO',
        shutterMode: 'AUTO',
        focusMode: 'AUTO',
        wbMode: 'AUTO',
        exposureCompensationIndex: 0,
      },
      videoSettings: {
        resolution: '4K',
        fps: 30,
        stabilizationMode: 'EIS',
        codec: 'H264',
        bitrateTier: 'STANDARD',
        hdrMode: 'SDR',
        audioInputId: 'auto',
      },
    }),
    saveCurrentAsProPreset: jest.fn().mockResolvedValue({
      id: 'preset_3',
      name: 'Current Snap',
      createdAtMs: 400,
      updatedAtMs: 400,
      cameraSettings: {
        lensFacing: 'BACK',
        aspectRatio: '4:3',
        captureFormat: 'JPEG',
        proPhotoMode: false,
        fullResolution: false,
        isoMode: 'AUTO',
        shutterMode: 'AUTO',
        focusMode: 'AUTO',
        wbMode: 'AUTO',
        exposureCompensationIndex: 0,
      },
      videoSettings: {
        resolution: '4K',
        fps: 30,
        stabilizationMode: 'EIS',
        codec: 'H264',
        bitrateTier: 'STANDARD',
        hdrMode: 'SDR',
        audioInputId: 'auto',
      },
    }),
    applyProPreset: jest.fn().mockResolvedValue({
      preset: {
        id: 'preset_1',
        name: 'Cinema 4K',
        createdAtMs: 100,
        updatedAtMs: 200,
        cameraSettings: {
          lensFacing: 'BACK',
          aspectRatio: '4:3',
          captureFormat: 'JPEG_RAW',
          proPhotoMode: true,
          fullResolution: true,
          isoMode: 'MANUAL',
          manualIso: 200,
          shutterMode: 'AUTO',
          focusMode: 'AUTO',
          wbMode: 'AUTO',
          exposureCompensationIndex: 0,
        },
        videoSettings: {
          resolution: '4K',
          fps: 24,
          stabilizationMode: 'OIS_EIS',
          codec: 'HEVC',
          bitrateTier: 'PRO',
          hdrMode: 'HLG10',
          audioInputId: 'auto',
        },
      },
      proControls: {
        cameraId: '0',
        isoMode: 'MANUAL',
        manualIso: 200,
        shutterMode: 'AUTO',
        focusMode: 'AUTO',
        wbMode: 'AUTO',
        afLocked: false,
        aeLocked: false,
        isFixedFocus: false,
        isManualSensorSupported: true,
        isManualFocusSupported: true,
        isManualWhiteBalanceSupported: true,
        isAfLockSupported: true,
        isAeLockSupported: true,
      },
      stillConfig: {
        format: 'JPEG_RAW',
        proPhotoMode: true,
        fullResolution: true,
        aspectRatio: '4:3',
        requiresFullResStillBinding: true,
      },
      videoConfig: {
        cameraId: '0',
        resolution: '4K',
        fps: 24,
        stabilizationMode: 'OIS_EIS',
        codec: 'HEVC',
        bitrateTier: 'PRO',
        targetBitrateBps: 90000000,
        hdrMode: 'HLG10',
        audioInputId: 'auto',
        supportedResolutions: ['720P', '1080P', '4K'],
        supportedFrameRates: [24, 30, 60],
        supportedStabilizationModes: ['OFF', 'EIS', 'OIS', 'OIS_EIS'],
        supportedCodecs: ['H264', 'HEVC'],
        supportedHdrModes: ['SDR', 'HLG10'],
      },
    }),
    renameProPreset: jest.fn().mockResolvedValue({
      id: 'preset_1',
      name: 'Renamed',
      createdAtMs: 100,
      updatedAtMs: 500,
      cameraSettings: {
        lensFacing: 'BACK',
        aspectRatio: '4:3',
        captureFormat: 'JPEG',
        proPhotoMode: false,
        fullResolution: false,
        isoMode: 'AUTO',
        shutterMode: 'AUTO',
        focusMode: 'AUTO',
        wbMode: 'AUTO',
        exposureCompensationIndex: 0,
      },
      videoSettings: {
        resolution: '4K',
        fps: 30,
        stabilizationMode: 'EIS',
        codec: 'H264',
        bitrateTier: 'STANDARD',
        hdrMode: 'SDR',
        audioInputId: 'auto',
      },
    }),
    deleteProPreset: jest.fn().mockResolvedValue(true),
    getConstants: () => ({}),
    ...overrides,
  };
}

describe('NativeCamera TS wrapper', () => {
  it('normalizes camera capability matrix strings and integer fields', () => {
    const normalized = normalizeCameraCapabilityMatrix(
      createSampleMatrixPayload(),
    );

    expect(normalized.deviceManufacturer).toBe('samsung');
    expect(normalized.deviceModel).toBe('SM-S931B');
    expect(normalized.sdkInt).toBe(35);
    expect(normalized.logicalCameraIdCount).toBe(2);
    expect(normalized.cameras[0].cameraId).toBe('0');
    expect(normalized.cameras[0].lensFacing).toBe('BACK');
    expect(normalized.cameras[0].hardwareLevel).toBe('LEVEL_3');
  });

  it('calls NativeCamera methods and forwards trimmed cameraId', async () => {
    const fakeSpec = createFakeSpec();
    expect(isNativeCameraAvailable(fakeSpec)).toBe(true);

    const matrix = await getCameraCapabilities(fakeSpec);
    expect(matrix.totalEnumeratedCameraCount).toBe(4);
    expect(fakeSpec.getCameraCapabilities).toHaveBeenCalledTimes(1);

    const preview = await startCameraPreview(
      { cameraId: ' 0 ', lensFacing: 'BACK' },
      fakeSpec,
    );
    expect(fakeSpec.startPreview).toHaveBeenCalledWith('0', 'BACK');
    expect(preview.isPreviewActive).toBe(true);

    const capture = await captureSmokePhoto(fakeSpec);
    expect(capture.width).toBe(4000);
    expect(capture.height).toBe(3000);

    const stopped = await stopCameraPreview(fakeSpec);
    expect(stopped.isPreviewActive).toBe(false);
  });

  it('throws NativeBridgeUnavailableError when NativeCamera is absent', async () => {
    expect(isNativeCameraAvailable(null)).toBe(false);

    await expect(getCameraCapabilities(null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(startCameraPreview({}, null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(stopCameraPreview(null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(captureSmokePhoto(null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(setCameraZoomRatio(2.0, {}, null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(setCameraLinearZoom(0.5, null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(focusCameraAtPoint(0.5, 0.5, null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(cancelCameraFocus(null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(setCameraExposureCompensation(1, {}, null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(setCameraFlashMode('ON', null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(setCameraAspectRatio('1:1', null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(capturePhoto({}, null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(getCameraPreferences(null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(
      updateCameraPreferences({ gridEnabled: true }, null),
    ).rejects.toThrow(NativeBridgeUnavailableError);
    expect(() => addCameraStateListener(() => {}, null)).toThrow(
      NativeBridgeUnavailableError,
    );
    expect(() => addFocusStateListener(() => {}, null)).toThrow(
      NativeBridgeUnavailableError,
    );
    expect(() => addZoomChangedListener(() => {}, null)).toThrow(
      NativeBridgeUnavailableError,
    );
    expect(() => addShutterListener(() => {}, null)).toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(startVideoRecording({}, null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(pauseVideoRecording(null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(resumeVideoRecording(null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(stopVideoRecording(null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(getVideoRecordingStatus(null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    expect(() => addVideoRecordingListener(() => {}, null)).toThrow(
      NativeBridgeUnavailableError,
    );
  });

  it('clamps zoom, focus coordinates, and exposure index safely', () => {
    expect(clampZoomRatio(0.2, { min: 0.6, max: 10 })).toBe(0.6);
    expect(clampZoomRatio(15, { min: 0.6, max: 10 })).toBe(10);
    expect(clampZoomRatio(Number.NaN, { min: 0.6, max: 10 })).toBe(0.6);

    expect(clampLinearZoom(-0.5)).toBe(0);
    expect(clampLinearZoom(1.5)).toBe(1);
    expect(clampLinearZoom(Number.POSITIVE_INFINITY)).toBe(0);

    expect(clampFocusPoint(-0.2, 1.8)).toEqual({ x: 0, y: 1 });
    expect(clampFocusPoint(Number.NaN, 0.3)).toEqual({ x: 0.5, y: 0.3 });

    expect(clampExposureCompensationIndex(-99, { min: -20, max: 20 })).toBe(
      -20,
    );
    expect(clampExposureCompensationIndex(99, { min: -20, max: 20 })).toBe(20);
    expect(clampExposureCompensationIndex(2.6, { min: -20, max: 20 })).toBe(3);
    expect(
      clampExposureCompensationIndex(Number.NaN, { min: -20, max: 20 }),
    ).toBe(0);
  });

  it('forwards camera controls with clamping and normalizes responses', async () => {
    const fakeSpec = createFakeSpec();

    const zoom = await setCameraZoomRatio(
      25,
      { range: { min: 0.6, max: 10 } },
      fakeSpec,
    );
    expect(fakeSpec.setZoomRatio).toHaveBeenCalledWith(10);
    expect(zoom.zoomRatio).toBe(3.0);

    const linear = await setCameraLinearZoom(2.0, fakeSpec);
    expect(fakeSpec.setLinearZoom).toHaveBeenCalledWith(1);
    expect(linear.linearZoom).toBe(0.5);

    const focus = await focusCameraAtPoint(-1, 2, fakeSpec);
    expect(fakeSpec.focusAtPoint).toHaveBeenCalledWith(0, 1);
    expect(focus.state).toBe('LOCKED');

    const cancelled = await cancelCameraFocus(fakeSpec);
    expect(fakeSpec.cancelFocusAndMetering).toHaveBeenCalledTimes(1);
    expect(cancelled.state).toBe('IDLE');

    const ev = await setCameraExposureCompensation(
      -50,
      { range: { min: -20, max: 20 } },
      fakeSpec,
    );
    expect(fakeSpec.setExposureCompensationIndex).toHaveBeenCalledWith(-20);
    expect(ev.exposureCompensationEv).toBe(-0.5);

    const flash = await setCameraFlashMode('TORCH', fakeSpec);
    expect(fakeSpec.setFlashMode).toHaveBeenCalledWith('TORCH');
    expect(flash.activeMode).toBe('TORCH');
    expect(flash.isTorchEnabled).toBe(true);
  });

  it('subscribes to NativeCamera events, normalizes payloads, and forwards remove', () => {
    let stateHandler:
      | ((payload: CameraStateChangedEventPayload) => void)
      | undefined;
    let focusHandler:
      | ((payload: FocusStateChangedEventPayload) => void)
      | undefined;
    let zoomHandler: ((payload: ZoomChangedEventPayload) => void) | undefined;
    const removeState = jest.fn();
    const removeFocus = jest.fn();
    const removeZoom = jest.fn();

    const fakeSpec = createFakeSpec({
      onCameraStateChanged: jest.fn(cb => {
        stateHandler = cb;
        return { remove: removeState };
      }),
      onFocusStateChanged: jest.fn(cb => {
        focusHandler = cb;
        return { remove: removeFocus };
      }),
      onZoomChanged: jest.fn(cb => {
        zoomHandler = cb;
        return { remove: removeZoom };
      }),
    });

    const onState = jest.fn();
    const onFocus = jest.fn();
    const onZoom = jest.fn();

    const sub1 = addCameraStateListener(onState, fakeSpec);
    const sub2 = addFocusStateListener(onFocus, fakeSpec);
    const sub3 = addZoomChangedListener(onZoom, fakeSpec);

    stateHandler?.({
      sessionState: ' previewing ',
      isPreviewActive: true,
      activeCameraId: ' 0 ',
      lensFacing: ' BACK ',
      hasAttachedSurface: true,
      hasBoundImageCapture: true,
      timestampMs: 100,
    });
    expect(onState).toHaveBeenCalledWith({
      sessionState: 'PREVIEWING',
      isPreviewActive: true,
      activeCameraId: '0',
      lensFacing: 'BACK',
      hasAttachedSurface: true,
      hasBoundImageCapture: true,
      timestampMs: 100,
    });

    focusHandler?.({
      cameraId: ' 2 ',
      state: 'fixed_focus',
      normalizedX: 1.5,
      normalizedY: -0.2,
      isFixedFocus: true,
      isFocusSuccessful: false,
      aeMetered: true,
      timestampMs: 200,
    });
    expect(onFocus).toHaveBeenCalledWith({
      cameraId: '2',
      state: 'FIXED_FOCUS',
      normalizedX: 1,
      normalizedY: 0,
      isFixedFocus: true,
      isFocusSuccessful: false,
      aeMetered: true,
      timestampMs: 200,
    });

    zoomHandler?.({
      cameraId: ' 0 ',
      zoomRatio: 20,
      linearZoom: 1.4,
      minZoomRatio: 0.6,
      maxZoomRatio: 10.0,
      isFixedFocus: false,
      timestampMs: 300,
    });
    expect(onZoom).toHaveBeenCalledWith({
      cameraId: '0',
      zoomRatio: 10,
      linearZoom: 1,
      minZoomRatio: 0.6,
      maxZoomRatio: 10.0,
      isFixedFocus: false,
      timestampMs: 300,
    });

    sub1.remove();
    sub2.remove();
    sub3.remove();
    expect(removeState).toHaveBeenCalledTimes(1);
    expect(removeFocus).toHaveBeenCalledTimes(1);
    expect(removeZoom).toHaveBeenCalledTimes(1);
  });

  it('captures photos, updates aspect ratio, persists preferences, and listens to shutter events', async () => {
    let shutterHandler: ((payload: ShutterEventPayload) => void) | undefined;
    const removeShutter = jest.fn();
    const fakeSpec = createFakeSpec({
      onShutter: jest.fn(cb => {
        shutterHandler = cb;
        return { remove: removeShutter };
      }),
    });

    const preview = await setCameraAspectRatio('1:1', fakeSpec);
    expect(fakeSpec.setAspectRatio).toHaveBeenCalledWith('1:1');
    expect(preview.isPreviewActive).toBe(true);

    const photo = await capturePhoto(
      { aspectRatio: '1:1', flashMode: 'AUTO', rotationDegrees: 90.4 },
      fakeSpec,
    );
    expect(fakeSpec.capturePhoto).toHaveBeenCalledWith({
      aspectRatio: '1:1',
      flashMode: 'AUTO',
      rotationDegrees: 90,
    });
    expect(photo.displayName).toBe('SHT_42.jpg');
    expect(photo.cameraId).toBe('0');
    expect(photo.lensFacing).toBe('BACK');
    expect(photo.flashMode).toBe('AUTO');
    expect(photo.exif.iso).toBe(100);

    const prefs = await getCameraPreferences(fakeSpec);
    expect(prefs).toEqual({
      activeCameraId: '0',
      lensFacing: 'BACK',
      aspectRatio: '16:9',
      timerSeconds: 3,
      flashMode: 'AUTO',
      gridEnabled: true,
      levelEnabled: false,
    });

    const updated = await updateCameraPreferences(
      { activeCameraId: ' 2 ', timerSeconds: 10, levelEnabled: true },
      fakeSpec,
    );
    expect(fakeSpec.updateCameraPreferences).toHaveBeenCalledWith({
      activeCameraId: '2',
      timerSeconds: 10,
      levelEnabled: true,
    });
    expect(updated.activeCameraId).toBe('2');
    expect(updated.timerSeconds).toBe(10);

    const onShutter = jest.fn();
    const shutterSub = addShutterListener(onShutter, fakeSpec);
    shutterHandler?.({
      cameraId: ' 0 ',
      lensFacing: 'back',
      aspectRatio: '1:1',
      flashMode: 'auto',
      timestampMs: 500,
    });
    expect(onShutter).toHaveBeenCalledWith({
      cameraId: '0',
      lensFacing: 'BACK',
      aspectRatio: '1:1',
      flashMode: 'AUTO',
      timestampMs: 500,
    });
    shutterSub.remove();
    expect(removeShutter).toHaveBeenCalledTimes(1);
  });

  it('starts, pauses, resumes, stops video recording and normalizes VideoRecordingEvent telemetry', async () => {
    let videoHandler:
      | ((payload: VideoRecordingEventPayload) => void)
      | undefined;
    const removeVideoListener = jest.fn();
    const fakeSpec = createFakeSpec({
      onVideoRecordingEvent: jest.fn(cb => {
        videoHandler = cb;
        return { remove: removeVideoListener };
      }),
    });

    const idleStatus = await getVideoRecordingStatus(fakeSpec);
    expect(idleStatus.state).toBe('IDLE');
    expect(idleStatus.elapsedDurationMs).toBe(0);
    expect(idleStatus.bytesWritten).toBe(0);

    const started = await startVideoRecording(
      { enableAudio: true, rotationDegrees: 90.4 },
      fakeSpec,
    );
    expect(fakeSpec.startRecording).toHaveBeenCalledWith({
      enableAudio: true,
      rotationDegrees: 90,
    });
    expect(started.state).toBe('STARTING');
    expect(started.cameraId).toBe('0');
    expect(started.lensFacing).toBe('BACK');
    expect(started.mutedFallback).toBe(true);

    const paused = await pauseVideoRecording(fakeSpec);
    expect(paused.state).toBe('PAUSED');
    expect(paused.isPaused).toBe(true);
    expect(paused.elapsedDurationMs).toBe(1200);

    const resumed = await resumeVideoRecording(fakeSpec);
    expect(resumed.state).toBe('RECORDING');
    expect(resumed.isPaused).toBe(false);

    const result = await stopVideoRecording(fakeSpec);
    expect(result.mediaUri).toBe('content://media/external/video/media/77');
    expect(result.displayName).toBe('SHT_77.mp4');
    expect(result.relativePath).toBe('Movies/Shutterly');
    expect(result.durationMs).toBe(3500);
    expect(result.cameraId).toBe('0');
    expect(result.lensFacing).toBe('BACK');
    expect(result.mutedFallback).toBe(true);

    const onVideoEvent = jest.fn();
    const videoSub = addVideoRecordingListener(onVideoEvent, fakeSpec);
    videoHandler?.({
      state: 'finalized',
      cameraId: ' 0 ',
      lensFacing: 'back',
      isRecording: false,
      isPaused: false,
      hasAudio: false,
      audioPermissionGranted: false,
      mutedFallback: true,
      elapsedDurationMs: 3500.7,
      bytesWritten: 2500000,
      outputUri: 'content://media/external/video/media/77',
      thumbnailUri: 'file:///cache/thumbnails/SHT_77_thumb.jpg',
      timestampMs: 800,
    });
    expect(onVideoEvent).toHaveBeenCalledWith({
      state: 'FINALIZED',
      cameraId: '0',
      lensFacing: 'BACK',
      isRecording: false,
      isPaused: false,
      hasAudio: false,
      audioPermissionGranted: false,
      mutedFallback: true,
      elapsedDurationMs: 3500,
      bytesWritten: 2500000,
      outputUri: 'content://media/external/video/media/77',
      thumbnailUri: 'file:///cache/thumbnails/SHT_77_thumb.jpg',
      timestampMs: 800,
    });
    videoSub.remove();
    expect(removeVideoListener).toHaveBeenCalledTimes(1);
  });

  it('starts/stops device orientation updates and normalizes orientation events', async () => {
    let orientationHandler:
      | ((payload: DeviceOrientationEventPayload) => void)
      | undefined;
    const removeOrientationListener = jest.fn();

    const fakeSpec = createFakeSpec({
      onDeviceOrientationChanged: jest.fn().mockImplementation(handler => {
        orientationHandler = handler;
        return { remove: removeOrientationListener };
      }),
    });

    await expect(startDeviceOrientationUpdates(fakeSpec)).resolves.toBe(true);
    await expect(stopDeviceOrientationUpdates(fakeSpec)).resolves.toBeUndefined();

    const listener = jest.fn();
    const sub = addDeviceOrientationListener(listener, fakeSpec);
    orientationHandler?.({
      rollDegrees: 91.2,
      levelOffsetDegrees: 1.2,
      orientationDegrees: 89,
      isFlat: false,
      isLevel: true,
      timestampMs: 555,
    });
    expect(listener).toHaveBeenCalledWith({
      rollDegrees: 91.2,
      levelOffsetDegrees: 1.2,
      orientationDegrees: 90,
      isFlat: false,
      isLevel: true,
      timestampMs: 555,
    });
    sub.remove();
    expect(removeOrientationListener).toHaveBeenCalledTimes(1);
  });

  it('clamps Pro manual parameters safely within hardware ranges', () => {
    expect(clampIso(10, { min: 25, max: 3200 })).toBe(25);
    expect(clampIso(6400, { min: 25, max: 3200 })).toBe(3200);
    expect(clampIso(Number.NaN, { min: 25, max: 3200 })).toBe(25);

    expect(
      clampShutterSpeedNs(1000, { min: 49854, max: 149993768 }),
    ).toBe(49854);
    expect(
      clampShutterSpeedNs(500000000, { min: 49854, max: 149993768 }),
    ).toBe(149993768);

    expect(clampFocusDistanceDiopters(15.0, 10.0)).toBe(10.0);
    expect(clampFocusDistanceDiopters(-2.0, 10.0)).toBe(0);
    expect(clampFocusDistanceDiopters(5.0, 0.0)).toBe(0);

    expect(clampColorTemperatureKelvin(1500, { min: 2000, max: 10000 })).toBe(
      2000,
    );
    expect(clampColorTemperatureKelvin(12000, { min: 2000, max: 10000 })).toBe(
      10000,
    );
  });

  it('delegates Pro control commands, manual lens selection, and normalizes onProTelemetryChanged', async () => {
    let telemetryHandler:
      | ((payload: ProTelemetryEventPayload) => void)
      | undefined;
    const removeTelemetryListener = jest.fn();

    const fakeSpec = createFakeSpec({
      onProTelemetryChanged: jest.fn().mockImplementation(handler => {
        telemetryHandler = handler;
        return { remove: removeTelemetryListener };
      }),
    });

    const initial = await getProControlState(fakeSpec);
    expect(initial.isoMode).toBe('AUTO');
    expect(initial.activePhysicalCameraId).toBe('5');

    const updated = await setProControls(
      {
        isoMode: 'MANUAL',
        manualIso: 400.4,
        shutterMode: 'MANUAL',
        manualShutterSpeedNs: 10_000_000,
        focusMode: 'MANUAL',
        manualFocusDistanceDiopters: 2.5,
        wbMode: 'MANUAL',
        colorTemperatureKelvin: 5200.2,
        aeLocked: true,
      },
      fakeSpec,
    );
    expect(fakeSpec.setProControls).toHaveBeenCalledWith({
      isoMode: 'MANUAL',
      manualIso: 400,
      shutterMode: 'MANUAL',
      manualShutterSpeedNs: 10_000_000,
      focusMode: 'MANUAL',
      manualFocusDistanceDiopters: 2.5,
      wbMode: 'MANUAL',
      colorTemperatureKelvin: 5200,
      aeLocked: true,
    });
    expect(updated.isoMode).toBe('MANUAL');
    expect(updated.manualIso).toBe(400);
    expect(updated.aeLocked).toBe(true);

    const reset = await resetProControls(fakeSpec);
    expect(reset.isoMode).toBe('AUTO');
    expect(reset.wbMode).toBe('AUTO');

    await selectManualLens({ cameraId: ' 0 ', zoomRatio: 3.0 }, fakeSpec);
    expect(fakeSpec.selectManualLens).toHaveBeenCalledWith({
      cameraId: '0',
      zoomRatio: 3.0,
    });

    const listener = jest.fn();
    const sub = addProTelemetryListener(listener, fakeSpec);
    telemetryHandler?.({
      cameraId: ' 0 ',
      activePhysicalCameraId: ' 6 ',
      activeFocalLengthMm: 7.0,
      activeApertureFNumber: 2.4,
      iso: 200.4,
      shutterSpeedNs: 8_333_333.2,
      focusDistanceDiopters: 1.25,
      colorTemperature: 5600.1,
      afLocked: true,
      aeLocked: false,
      isoMode: 'manual',
      shutterMode: 'auto',
      focusMode: 'auto',
      wbMode: 'daylight',
      isFixedFocus: false,
      afState: ' FOCUSED_LOCKED ',
      aeState: ' CONVERGED ',
      awbState: ' CONVERGED ',
      timestampMs: 999,
    });
    expect(listener).toHaveBeenCalledWith({
      cameraId: '0',
      activePhysicalCameraId: '6',
      activeFocalLengthMm: 7.0,
      activeApertureFNumber: 2.4,
      iso: 200,
      shutterSpeedNs: 8_333_333,
      focusDistanceDiopters: 1.25,
      colorTemperature: 5600,
      afLocked: true,
      aeLocked: false,
      isoMode: 'MANUAL',
      shutterMode: 'AUTO',
      focusMode: 'AUTO',
      wbMode: 'DAYLIGHT',
      isFixedFocus: false,
      afState: 'FOCUSED_LOCKED',
      aeState: 'CONVERGED',
      awbState: 'CONVERGED',
      timestampMs: 999,
    });
    sub.remove();
    expect(removeTelemetryListener).toHaveBeenCalledTimes(1);
  });

  it('computes aspect-ratio still resolutions and delegates still config, JPEG+RAW capture, and burst APIs', async () => {
    const matrix = normalizeCameraCapabilityMatrix({
      ...createSampleMatrixPayload(),
      cameras: [
        {
          ...createSampleMatrixPayload().cameras[0],
          supportsHeif: true,
          supportedStillFormats: ['JPEG', 'RAW_SENSOR', 'HEIC'],
          streamCapabilities: [
            {
              formatCode: 256,
              formatName: 'JPEG',
              outputCount: 4,
              highResolutionCount: 0,
              sampleResolutions: [
                { width: 4080, height: 3060, megapixels: 12.48 },
                { width: 3840, height: 2160, megapixels: 8.29 },
              ],
              resolutions: [
                { width: 4080, height: 3060, megapixels: 12.48 },
                { width: 3840, height: 2160, megapixels: 8.29 },
                { width: 1920, height: 1440, megapixels: 2.76 },
                { width: 1920, height: 1080, megapixels: 2.07 },
              ],
            },
          ],
        },
      ],
    });

    expect(matrix.cameras[0].supportsHeif).toBe(true);
    const fourThree = getSupportedStillResolutions(matrix.cameras[0], '4:3');
    expect(fourThree.map(r => `${r.width}x${r.height}`)).toEqual([
      '4080x3060',
      '1920x1440',
    ]);
    const sixteenNine = getSupportedStillResolutions(matrix.cameras[0], '16:9');
    expect(sixteenNine.map(r => `${r.width}x${r.height}`)).toEqual([
      '3840x2160',
      '1920x1080',
    ]);
    const oneOne = getSupportedStillResolutions(matrix.cameras[0], '1:1');
    expect(oneOne[0]).toEqual({
      width: 3060,
      height: 3060,
      megapixels: 9.36,
      aspectRatio: '1:1',
      captureWidth: 4080,
      captureHeight: 3060,
    });

    let burstHandler: ((payload: BurstCaptureEventPayload) => void) | undefined;
    const removeBurstListener = jest.fn();
    const fakeSpec = createFakeSpec({
      capturePhoto: jest.fn().mockResolvedValue({
        mediaUri: 'content://media/external/images/media/500',
        thumbnailUri: 'file:///cache/thumbnails/SHT_500_thumb.jpg',
        thumbnailWidth: 360,
        thumbnailHeight: 270,
        displayName: 'SHT_500.jpg',
        relativePath: 'Pictures/Shutterly',
        fileSizeBytes: 3000000,
        width: 4080,
        height: 3060,
        captureDurationMs: 250,
        capturedAtMs: 1765539679000,
        cameraId: '0',
        lensFacing: 'BACK',
        aspectRatio: '4:3',
        flashMode: 'OFF',
        mimeType: 'image/jpeg',
        captureFormat: 'JPEG_RAW',
        captureGroupId: 'cap_500',
        rawMediaUri: 'content://media/external/images/media/501',
        rawDisplayName: ' SHT_500.dng ',
        rawFileSizeBytes: 24000000,
        rawWidth: 4080,
        rawHeight: 3060,
        exif: { orientation: 1, rotationDegrees: 0 },
      }),
      onBurstCaptureEvent: jest.fn().mockImplementation(handler => {
        burstHandler = handler;
        return { remove: removeBurstListener };
      }),
    });

    const initialCfg = await getStillCaptureConfig(fakeSpec);
    expect(initialCfg.format).toBe('JPEG');

    const updatedCfg = await setStillCaptureConfig(
      {
        format: 'JPEG_RAW',
        proPhotoMode: true,
        targetResolution: { width: 4080, height: 3060, megapixels: 12.48 },
      },
      fakeSpec,
    );
    expect(updatedCfg.format).toBe('JPEG_RAW');
    expect(updatedCfg.requiresFullResStillBinding).toBe(true);

    const pairPhoto = await capturePhoto(
      {
        format: 'JPEG_RAW',
        targetResolution: { width: 4080, height: 3060, megapixels: 12.48 },
      },
      fakeSpec,
    );
    expect(pairPhoto.captureFormat).toBe('JPEG_RAW');
    expect(pairPhoto.captureGroupId).toBe('cap_500');
    expect(pairPhoto.rawMediaUri).toBe(
      'content://media/external/images/media/501',
    );
    expect(pairPhoto.rawDisplayName).toBe('SHT_500.dng');

    const burstStart = await startBurstCapture(
      { maxFrames: 10.2, format: 'JPEG' },
      fakeSpec,
    );
    expect(fakeSpec.startBurstCapture).toHaveBeenCalledWith({
      maxFrames: 10,
      format: 'JPEG',
    });
    expect(burstStart.isActive).toBe(true);

    const burstStatus = await getBurstCaptureStatus(fakeSpec);
    expect(burstStatus.state).toBe('IDLE');

    const burstResult = await stopBurstCapture(fakeSpec);
    expect(burstResult.state).toBe('COMPLETED');
    expect(burstResult.framesSaved).toBe(5);

    const burstListener = jest.fn();
    const burstSub = addBurstCaptureListener(burstListener, fakeSpec);
    burstHandler?.({
      burstId: 'burst_1',
      state: 'capturing',
      cameraId: ' 0 ',
      lensFacing: 'back',
      captureFormat: 'jpeg',
      isActive: true,
      framesCaptured: 3,
      framesSaved: 2,
      failedFrames: 0,
      inFlightCaptures: 1,
      inFlightSaves: 1,
      maxFrames: 10,
      timestampMs: 1234,
    });
    expect(burstListener).toHaveBeenCalledWith(
      expect.objectContaining({
        burstId: 'burst_1',
        state: 'CAPTURING',
        cameraId: '0',
        lensFacing: 'BACK',
        captureFormat: 'JPEG',
        framesCaptured: 3,
        framesSaved: 2,
      }),
    );
    burstSub.remove();
    expect(removeBurstListener).toHaveBeenCalledTimes(1);
  });

  it('clamps monitoring settings, guards fixed-focus peaking, and normalizes onHistogramUpdated events', async () => {
    expect(clampFocusPeakingSensitivity(0.01)).toBe(0.1);
    expect(clampFocusPeakingSensitivity(1.5)).toBe(1.0);
    expect(clampFocusPeakingSensitivity(Number.NaN)).toBe(0.5);
    expect(clampZebraThreshold(0.5)).toBe(0.7);
    expect(clampZebraThreshold(1.2)).toBe(1.0);
    expect(clampZebraThreshold(Number.NaN)).toBe(0.95);

    const fixedStatus = normalizeMonitoringStatus({
      histogramEnabled: true,
      rgbHistogramEnabled: false,
      focusPeakingEnabled: true,
      focusPeakingActive: true,
      focusPeakingColor: ' cyan ',
      focusPeakingSensitivity: 2.0,
      zebraEnabled: true,
      zebraThreshold: 0.4,
      isAnalyzerAttached: true,
      isFixedFocus: true,
    });
    expect(fixedStatus.focusPeakingActive).toBe(false);
    expect(fixedStatus.focusPeakingColor).toBe('CYAN');
    expect(fixedStatus.focusPeakingSensitivity).toBe(1.0);
    expect(fixedStatus.zebraThreshold).toBe(0.7);

    const normalizedHist = normalizeHistogramUpdatedEvent({
      cameraId: ' 0 ',
      bins: [1.4, -0.2, 0.5],
      redBins: [0.25],
      meanLuminance: 1.5,
      shadowClippingRatio: -0.1,
      highlightClippingRatio: 0.3,
      sampleCount: 76800.7,
      timestampMs: 999,
    });
    expect(normalizedHist.cameraId).toBe('0');
    expect(normalizedHist.bins).toHaveLength(64);
    expect(normalizedHist.bins[0]).toBe(1);
    expect(normalizedHist.bins[1]).toBe(0);
    expect(normalizedHist.bins[2]).toBe(0.5);
    expect(normalizedHist.redBins).toHaveLength(64);
    expect(normalizedHist.redBins?.[0]).toBe(0.25);
    expect(normalizedHist.meanLuminance).toBe(1);
    expect(normalizedHist.shadowClippingRatio).toBe(0);
    expect(normalizedHist.sampleCount).toBe(76800);

    let histogramHandler:
      | ((payload: HistogramUpdatedEventPayload) => void)
      | undefined;
    const removeHistListener = jest.fn();
    const fakeSpec = createFakeSpec({
      onHistogramUpdated: jest.fn().mockImplementation(handler => {
        histogramHandler = handler;
        return { remove: removeHistListener };
      }),
    });

    const initial = await getMonitoringConfig(fakeSpec);
    expect(initial.isAnalyzerAttached).toBe(false);

    const updated = await setMonitoringConfig(
      {
        histogramEnabled: true,
        rgbHistogramEnabled: true,
        focusPeakingEnabled: true,
        focusPeakingColor: 'CYAN',
        focusPeakingSensitivity: 1.8,
        zebraEnabled: true,
        zebraThreshold: 0.5,
      },
      fakeSpec,
    );
    expect(fakeSpec.setMonitoringConfig).toHaveBeenCalledWith({
      histogramEnabled: true,
      rgbHistogramEnabled: true,
      focusPeakingEnabled: true,
      focusPeakingColor: 'CYAN',
      focusPeakingSensitivity: 1.0,
      zebraEnabled: true,
      zebraThreshold: 0.7,
    });
    expect(updated.isAnalyzerAttached).toBe(true);
    expect(updated.focusPeakingActive).toBe(true);

    const reset = await resetMonitoringConfig(fakeSpec);
    expect(reset.isAnalyzerAttached).toBe(false);

    const histListener = jest.fn();
    const histSub = addHistogramListener(histListener, fakeSpec);
    histogramHandler?.({
      cameraId: ' 0 ',
      bins: [0.5, 1.0],
      meanLuminance: 0.45,
      shadowClippingRatio: 0.02,
      highlightClippingRatio: 0.08,
      sampleCount: 19200,
      timestampMs: 777,
    });
    expect(histListener).toHaveBeenCalledWith(
      expect.objectContaining({
        cameraId: '0',
        meanLuminance: 0.45,
        sampleCount: 19200,
      }),
    );
    histSub.remove();
    expect(removeHistListener).toHaveBeenCalledTimes(1);
    await expect(getMonitoringConfig(null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
  });

  it('delegates advanced video config, audio input routing, and Pro preset CRUD across NativeCamera', async () => {
    let audioHandler:
      | ((payload: AudioInputsSnapshotPayload) => void)
      | undefined;
    const removeAudioListener = jest.fn();
    const fakeSpec = createFakeSpec({
      onAudioInputsChanged: jest.fn().mockImplementation(handler => {
        audioHandler = handler;
        return { remove: removeAudioListener };
      }),
    });

    const initialVideo = await getVideoConfig(fakeSpec);
    expect(initialVideo.resolution).toBe('4K');
    expect(initialVideo.supportedHdrModes).toContain('HLG10');

    const updatedVideo = await setVideoConfig(
      {
        resolution: '4K',
        fps: 60,
        stabilizationMode: 'OIS_EIS',
        codec: 'HEVC',
        bitrateTier: 'HIGH',
        hdrMode: 'HLG10',
        audioInputId: ' device_42 ',
      },
      fakeSpec,
    );
    expect(fakeSpec.setVideoConfig).toHaveBeenCalledWith({
      resolution: '4K',
      fps: 60,
      stabilizationMode: 'OIS_EIS',
      codec: 'HEVC',
      bitrateTier: 'HIGH',
      hdrMode: 'HLG10',
      audioInputId: 'device_42',
    });
    expect(updatedVideo.codec).toBe('HEVC');
    expect(updatedVideo.hdrMode).toBe('HLG10');

    const resetVideo = await resetVideoConfig(fakeSpec);
    expect(resetVideo.hdrMode).toBe('SDR');

    const audioInitial = await getAudioInputs(fakeSpec);
    expect(audioInitial.activeInputType).toBe('BUILTIN');
    const audioSelected = await setPreferredAudioInput(' device_42 ', fakeSpec);
    expect(fakeSpec.setPreferredAudioInput).toHaveBeenCalledWith('device_42');
    expect(audioSelected.hasExternalMic).toBe(true);

    const audioListener = jest.fn();
    const audioSub = addAudioInputsListener(audioListener, fakeSpec);
    audioHandler?.({
      devices: [],
      selectedInputId: 'device_42',
      activeInputId: 'builtin',
      activeInputType: 'BUILTIN',
      activeInputName: 'Built-in Mic',
      hasExternalMic: false,
      fallbackToBuiltin: true,
      timestampMs: 999,
    });
    expect(audioListener).toHaveBeenCalledWith(
      expect.objectContaining({
        fallbackToBuiltin: true,
        activeInputId: 'builtin',
      }),
    );
    audioSub.remove();
    expect(removeAudioListener).toHaveBeenCalledTimes(1);

    const presets = await getProPresets(fakeSpec);
    expect(presets).toHaveLength(1);
    expect(presets[0].name).toBe('Cinema 4K');

    const saved = await saveProPreset({ name: ' Night Raw ' }, fakeSpec);
    expect(saved.id).toBe('preset_2');

    const savedCurrent = await saveCurrentAsProPreset(
      ' Current Snap ',
      fakeSpec,
    );
    expect(fakeSpec.saveCurrentAsProPreset).toHaveBeenCalledWith(
      'Current Snap',
    );
    expect(savedCurrent.id).toBe('preset_3');

    const applied = await applyProPreset(' preset_1 ', fakeSpec);
    expect(applied.proControls.manualIso).toBe(200);
    expect(applied.videoConfig.hdrMode).toBe('HLG10');

    const renamed = await renameProPreset('preset_1', ' Renamed ', fakeSpec);
    expect(renamed.name).toBe('Renamed');

    const deleted = await deleteProPreset(' preset_1 ', fakeSpec);
    expect(deleted).toBe(true);

    await expect(getVideoConfig(null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
    await expect(getProPresets(null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
  });
});
