import React, { useEffect } from 'react';
import { PermissionsAndroid, Platform } from 'react-native';
import ReactTestRenderer from 'react-test-renderer';
import * as camera from '../../../native/camera';
import { useCameraController } from '../useCameraController';

function buildProMatrix(): camera.CameraCapabilityMatrix {
  return {
    generatedAtMs: 1700000000000,
    deviceManufacturer: 'samsung',
    deviceModel: 'SM-S931B',
    sdkInt: 36,
    logicalCameraIdCount: 4,
    totalEnumeratedCameraCount: 6,
    cameraXAvailable: true,
    cameraXExtensionsAvailable: true,
    cameras: [
      {
        cameraId: '0',
        listedInCameraIdList: true,
        isPhysicalOnly: false,
        parentLogicalIds: [],
        lensFacing: 'BACK',
        hardwareLevel: 'LEVEL_3',
        isLogicalMultiCamera: true,
        physicalCameraIds: ['2', '5', '6'],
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
        supportsUltraHighResolution: false,
        supportsHeif: true,
        supportedStillFormats: ['JPEG', 'RAW_SENSOR', 'HEIC'],
        streamCapabilities: [
          {
            formatCode: 256,
            formatName: 'JPEG',
            outputCount: 1,
            maxResolution: { width: 4080, height: 3060, megapixels: 12.48 },
            highResolutionCount: 1,
            sampleResolutions: [
              { width: 4080, height: 3060, megapixels: 12.48 },
              { width: 1920, height: 1440, megapixels: 2.76 },
            ],
            resolutions: [
              { width: 4080, height: 3060, megapixels: 12.48 },
              { width: 1920, height: 1440, megapixels: 2.76 },
            ],
          },
        ],
        maxResolutionStreamCapabilities: [],
        manualSensor: {
          isoRange: { min: 25, max: 3200 },
          exposureTimeRangeNs: { min: 50_000, max: 150_000_000 },
          focusDistanceCalibration: 'APPROXIMATE',
          minimumFocusDistanceDiopters: 10.0,
          hyperfocalDistanceDiopters: 0.35,
          exposureCompensationRange: { min: -20, max: 20 },
          exposureCompensationStep: 0.1,
          zoomRatioRange: { min: 0.6, max: 10.0 },
          aeModes: ['ON', 'ON_AUTO_FLASH'],
          afModes: ['CONTINUOUS_PICTURE', 'AUTO'],
          awbModes: ['AUTO', 'DAYLIGHT', 'INCANDESCENT', 'OFF'],
          opticalStabilizationModes: ['ON'],
          videoStabilizationModes: ['ON'],
          colorTemperatureRange: { min: 2000, max: 10000 },
          aeLockAvailable: true,
          supportsManualWhiteBalance: true,
          supportsColorTemperature: true,
        },
        cameraXExtensions: [],
      },
      {
        cameraId: '2',
        listedInCameraIdList: true,
        isPhysicalOnly: false,
        parentLogicalIds: ['0'],
        lensFacing: 'BACK',
        hardwareLevel: 'LIMITED',
        isLogicalMultiCamera: false,
        physicalCameraIds: [],
        sensorOrientation: 90,
        focalLengthsMm: [2.2],
        aperturesFNumber: [2.2],
        capabilities: ['BACKWARD_COMPATIBLE'],
        supportsRaw: false,
        supportsManualSensor: false,
        supportsManualPostProcessing: false,
        supportsReadSensorSettings: false,
        supportsBurstCapture: true,
        supportsTenBitDynamicRange: false,
        supportsUltraHighResolution: false,
        streamCapabilities: [],
        maxResolutionStreamCapabilities: [],
        manualSensor: {
          focusDistanceCalibration: 'UNCALIBRATED',
          minimumFocusDistanceDiopters: 0.0,
          exposureCompensationRange: { min: -20, max: 20 },
          exposureCompensationStep: 0.1,
          zoomRatioRange: { min: 1.0, max: 8.0 },
          aeModes: ['ON'],
          afModes: ['OFF'],
          awbModes: ['AUTO'],
          opticalStabilizationModes: ['OFF'],
          videoStabilizationModes: ['OFF'],
        },
        cameraXExtensions: [],
      },
    ],
  };
}

type ControllerSnapshot = ReturnType<typeof useCameraController>;

function ControllerHarness({
  onUpdate,
}: {
  onUpdate: (ctrl: ControllerSnapshot) => void;
}) {
  const ctrl = useCameraController();
  useEffect(() => {
    onUpdate(ctrl);
  }, [ctrl, onUpdate]);
  return null;
}

describe('useCameraController hook', () => {
  const originalPlatformOs = Platform.OS;

  beforeEach(() => {
    Object.defineProperty(Platform, 'OS', {
      configurable: true,
      value: 'android',
    });
    jest.spyOn(PermissionsAndroid, 'check').mockResolvedValue(true);
    jest
      .spyOn(PermissionsAndroid, 'request')
      .mockResolvedValue(PermissionsAndroid.RESULTS.GRANTED);
  });

  afterEach(() => {
    Object.defineProperty(Platform, 'OS', {
      configurable: true,
      value: originalPlatformOs,
    });
    jest.restoreAllMocks();
  });

  function mockBridge() {
    let burstListener: ((e: camera.BurstCaptureEvent) => void) | null = null;

    jest.spyOn(camera, 'isNativeCameraAvailable').mockReturnValue(true);
    jest
      .spyOn(camera, 'getCameraCapabilities')
      .mockResolvedValue(buildProMatrix());
    jest.spyOn(camera, 'getCameraPreferences').mockResolvedValue({
      lensFacing: 'BACK',
      aspectRatio: '4:3',
      timerSeconds: 0,
      flashMode: 'OFF',
      gridEnabled: false,
      levelEnabled: false,
    });
    jest.spyOn(camera, 'updateCameraPreferences').mockImplementation(async p => ({
      lensFacing: p.lensFacing ?? 'BACK',
      aspectRatio: p.aspectRatio ?? '4:3',
      timerSeconds: p.timerSeconds ?? 0,
      flashMode: p.flashMode ?? 'OFF',
      gridEnabled: p.gridEnabled ?? false,
      levelEnabled: p.levelEnabled ?? false,
      ...(p.activeCameraId ? { activeCameraId: p.activeCameraId } : {}),
    }));
    jest.spyOn(camera, 'startCameraPreview').mockImplementation(async opts => ({
      isPreviewActive: true,
      activeCameraId: opts?.cameraId ?? '0',
      lensFacing: opts?.lensFacing ?? 'BACK',
      hasAttachedSurface: true,
      hasBoundImageCapture: true,
      sessionState: 'PREVIEWING',
    }));
    jest.spyOn(camera, 'stopCameraPreview').mockResolvedValue({
      isPreviewActive: false,
      hasAttachedSurface: false,
      hasBoundImageCapture: false,
      sessionState: 'IDLE',
    });
    jest.spyOn(camera, 'setCameraZoomRatio').mockImplementation(async z => ({
      cameraId: '0',
      zoomRatio: z,
      linearZoom: 0.2,
      minZoomRatio: 0.6,
      maxZoomRatio: 10.0,
      isFixedFocus: z < 1.0,
    }));
    jest.spyOn(camera, 'selectManualLens').mockImplementation(async opts => ({
      isPreviewActive: true,
      activeCameraId: opts.cameraId,
      lensFacing: opts.cameraId === '1' ? 'FRONT' : 'BACK',
      hasAttachedSurface: true,
      hasBoundImageCapture: true,
      sessionState: 'PREVIEWING',
    }));
    jest.spyOn(camera, 'getProControlState').mockResolvedValue({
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
    });
    jest.spyOn(camera, 'setProControls').mockImplementation(async patch => ({
      cameraId: '0',
      isoMode: patch.isoMode ?? 'AUTO',
      manualIso: patch.manualIso,
      shutterMode: patch.shutterMode ?? 'AUTO',
      manualShutterSpeedNs: patch.manualShutterSpeedNs,
      focusMode: patch.focusMode ?? 'AUTO',
      manualFocusDistanceDiopters: patch.manualFocusDistanceDiopters,
      wbMode: patch.wbMode ?? 'AUTO',
      colorTemperatureKelvin: patch.colorTemperatureKelvin,
      afLocked: patch.afLocked ?? false,
      aeLocked: patch.aeLocked ?? false,
      isFixedFocus: false,
      isManualSensorSupported: true,
      isManualFocusSupported: true,
      isManualWhiteBalanceSupported: true,
      isAfLockSupported: true,
      isAeLockSupported: true,
    }));
    jest.spyOn(camera, 'resetProControls').mockResolvedValue({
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
    });
    jest.spyOn(camera, 'getStillCaptureConfig').mockResolvedValue({
      format: 'JPEG',
      proPhotoMode: false,
      fullResolution: false,
      aspectRatio: '4:3',
      requiresFullResStillBinding: false,
    });
    jest.spyOn(camera, 'setStillCaptureConfig').mockImplementation(async p => ({
      format: p.format ?? 'JPEG',
      proPhotoMode: p.proPhotoMode ?? false,
      fullResolution: p.fullResolution ?? false,
      targetResolution: p.targetResolution,
      aspectRatio: p.aspectRatio ?? '4:3',
      requiresFullResStillBinding: Boolean(p.proPhotoMode || p.fullResolution),
    }));
    jest.spyOn(camera, 'getMonitoringConfig').mockResolvedValue({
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
    });
    jest.spyOn(camera, 'setMonitoringConfig').mockImplementation(async p => ({
      histogramEnabled: p.histogramEnabled ?? false,
      rgbHistogramEnabled: p.rgbHistogramEnabled ?? false,
      focusPeakingEnabled: p.focusPeakingEnabled ?? false,
      focusPeakingActive: p.focusPeakingEnabled ?? false,
      focusPeakingColor: p.focusPeakingColor ?? 'RED',
      focusPeakingSensitivity: p.focusPeakingSensitivity ?? 0.5,
      zebraEnabled: p.zebraEnabled ?? false,
      zebraThreshold: p.zebraThreshold ?? 0.95,
      isAnalyzerAttached: Boolean(p.histogramEnabled || p.focusPeakingEnabled || p.zebraEnabled),
      isFixedFocus: false,
    }));
    jest.spyOn(camera, 'getVideoConfig').mockResolvedValue({
      cameraId: '0',
      resolution: '4K',
      fps: 30,
      stabilizationMode: 'EIS',
      codec: 'H264',
      bitrateTier: 'STANDARD',
      targetBitrateBps: 45_000_000,
      hdrMode: 'SDR',
      audioInputId: 'auto',
      supportedResolutions: ['720P', '1080P', '4K'],
      supportedFrameRates: [24, 30, 60],
      supportedStabilizationModes: ['OFF', 'EIS', 'OIS', 'OIS_EIS'],
      supportedCodecs: ['H264', 'HEVC'],
      supportedHdrModes: ['SDR', 'HLG10'],
    });
    jest.spyOn(camera, 'setVideoConfig').mockImplementation(async p => ({
      cameraId: '0',
      resolution: p.resolution ?? '4K',
      fps: p.fps ?? 30,
      stabilizationMode: p.stabilizationMode ?? 'EIS',
      codec: p.codec ?? 'H264',
      bitrateTier: p.bitrateTier ?? 'STANDARD',
      targetBitrateBps: 45_000_000,
      hdrMode: p.hdrMode ?? 'SDR',
      audioInputId: p.audioInputId ?? 'auto',
      supportedResolutions: ['720P', '1080P', '4K'],
      supportedFrameRates: [24, 30, 60],
      supportedStabilizationModes: ['OFF', 'EIS', 'OIS', 'OIS_EIS'],
      supportedCodecs: ['H264', 'HEVC'],
      supportedHdrModes: ['SDR', 'HLG10'],
    }));
    jest.spyOn(camera, 'getAudioInputs').mockResolvedValue({
      devices: [
        {
          id: 'builtin',
          name: 'Built-in Mic',
          type: 'BUILTIN',
          isExternal: false,
          isDefault: true,
          sampleRates: [48000],
          channelCounts: [1],
        },
        {
          id: 'usb-9',
          name: 'Rode USB-C',
          type: 'USB',
          isExternal: true,
          isDefault: false,
          sampleRates: [48000],
          channelCounts: [2],
        },
      ],
      selectedInputId: 'auto',
      activeInputId: 'usb-9',
      activeInputType: 'USB',
      activeInputName: 'Rode USB-C',
      hasExternalMic: true,
      fallbackToBuiltin: false,
      timestampMs: 1000,
    });
    jest.spyOn(camera, 'setPreferredAudioInput').mockImplementation(async id => ({
      devices: [],
      selectedInputId: id,
      activeInputId: id,
      activeInputType: id === 'usb-9' ? 'USB' : 'BUILTIN',
      activeInputName: id === 'usb-9' ? 'Rode USB-C' : 'Built-in Mic',
      hasExternalMic: id === 'usb-9',
      fallbackToBuiltin: false,
      timestampMs: 1001,
    }));
    jest.spyOn(camera, 'getProPresets').mockResolvedValue([]);
    jest.spyOn(camera, 'saveCurrentAsProPreset').mockImplementation(async name => ({
      id: 'preset-1',
      name,
      createdAtMs: 1000,
      updatedAtMs: 1000,
      cameraSettings: {
        cameraId: '0',
        lensFacing: 'BACK',
        zoomRatio: 1.0,
        aspectRatio: '4:3',
        captureFormat: 'JPEG_RAW',
        proPhotoMode: true,
        fullResolution: true,
        isoMode: 'MANUAL',
        manualIso: 400,
        shutterMode: 'MANUAL',
        manualShutterSpeedNs: 4_000_000,
        focusMode: 'AUTO',
        wbMode: 'DAYLIGHT',
        exposureCompensationIndex: 0,
      },
      videoSettings: {
        resolution: '4K',
        fps: 60,
        stabilizationMode: 'OIS_EIS',
        codec: 'HEVC',
        bitrateTier: 'HIGH',
        hdrMode: 'HLG10',
        audioInputId: 'usb-9',
      },
    }));
    jest.spyOn(camera, 'applyProPreset').mockResolvedValue({
      preset: {
        id: 'preset-1',
        name: 'Night Street',
        createdAtMs: 1000,
        updatedAtMs: 1000,
        cameraSettings: {
          cameraId: '0',
          lensFacing: 'BACK',
          zoomRatio: 3.0,
          aspectRatio: '16:9',
          captureFormat: 'RAW',
          proPhotoMode: true,
          fullResolution: true,
          isoMode: 'MANUAL',
          manualIso: 800,
          shutterMode: 'AUTO',
          focusMode: 'AUTO',
          wbMode: 'AUTO',
          exposureCompensationIndex: 2,
        },
        videoSettings: {
          resolution: '4K',
          fps: 60,
          stabilizationMode: 'OIS_EIS',
          codec: 'HEVC',
          bitrateTier: 'HIGH',
          hdrMode: 'HLG10',
          audioInputId: 'auto',
        },
      },
      proControls: {
        cameraId: '0',
        isoMode: 'MANUAL',
        manualIso: 800,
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
        format: 'RAW',
        proPhotoMode: true,
        fullResolution: true,
        aspectRatio: '16:9',
        requiresFullResStillBinding: true,
      },
      videoConfig: {
        cameraId: '0',
        resolution: '4K',
        fps: 60,
        stabilizationMode: 'OIS_EIS',
        codec: 'HEVC',
        bitrateTier: 'HIGH',
        targetBitrateBps: 75_000_000,
        hdrMode: 'HLG10',
        audioInputId: 'auto',
        supportedResolutions: ['720P', '1080P', '4K'],
        supportedFrameRates: [24, 30, 60],
        supportedStabilizationModes: ['OFF', 'EIS', 'OIS', 'OIS_EIS'],
        supportedCodecs: ['H264', 'HEVC'],
        supportedHdrModes: ['SDR', 'HLG10'],
      },
    });
    jest.spyOn(camera, 'startBurstCapture').mockResolvedValue({
      burstId: 'burst-1',
      state: 'CAPTURING',
      cameraId: '0',
      lensFacing: 'BACK',
      captureFormat: 'JPEG',
      isActive: true,
      framesCaptured: 1,
      framesSaved: 0,
      failedFrames: 0,
      inFlightCaptures: 1,
      inFlightSaves: 0,
      maxFrames: 20,
    });
    jest.spyOn(camera, 'stopBurstCapture').mockResolvedValue({
      burstId: 'burst-1',
      state: 'COMPLETED',
      cameraId: '0',
      lensFacing: 'BACK',
      captureFormat: 'JPEG',
      framesRequested: 20,
      framesCaptured: 4,
      framesSaved: 4,
      failedFrames: 0,
      durationMs: 900,
      items: [
        {
          mediaUri: 'content://media/external/images/media/404',
          displayName: 'SHT_BURST_4.jpg',
          relativePath: 'Pictures/Shutterly',
          fileSizeBytes: 2_100_000,
          width: 4080,
          height: 3060,
          thumbnailWidth: 360,
          thumbnailHeight: 270,
          captureDurationMs: 120,
          capturedAtMs: 1765539680000,
          cameraId: '0',
          lensFacing: 'BACK',
          aspectRatio: '4:3',
          flashMode: 'OFF',
          exif: { orientation: 1, rotationDegrees: 0, iso: 200 },
        },
      ],
    });
    jest.spyOn(camera, 'startVideoRecording').mockResolvedValue({
      state: 'RECORDING',
      cameraId: '0',
      lensFacing: 'BACK',
      isRecording: true,
      isPaused: false,
      hasAudio: true,
      audioPermissionGranted: true,
      mutedFallback: false,
      elapsedDurationMs: 0,
      bytesWritten: 0,
      activeAudioInputId: 'usb-9',
      activeAudioInputName: 'Rode USB-C',
      activeAudioInputType: 'USB',
    });

    jest
      .spyOn(camera, 'startDeviceOrientationUpdates')
      .mockResolvedValue(true);
    jest
      .spyOn(camera, 'stopDeviceOrientationUpdates')
      .mockResolvedValue(undefined);
    jest
      .spyOn(camera, 'addCameraStateListener')
      .mockReturnValue({ remove: jest.fn() });
    jest
      .spyOn(camera, 'addFocusStateListener')
      .mockReturnValue({ remove: jest.fn() });
    jest
      .spyOn(camera, 'addZoomChangedListener')
      .mockReturnValue({ remove: jest.fn() });
    jest
      .spyOn(camera, 'addShutterListener')
      .mockReturnValue({ remove: jest.fn() });
    jest
      .spyOn(camera, 'addVideoRecordingListener')
      .mockReturnValue({ remove: jest.fn() });
    jest
      .spyOn(camera, 'addDeviceOrientationListener')
      .mockReturnValue({ remove: jest.fn() });
    jest
      .spyOn(camera, 'addProTelemetryListener')
      .mockReturnValue({ remove: jest.fn() });
    jest
      .spyOn(camera, 'addBurstCaptureListener')
      .mockImplementation(listener => {
        burstListener = listener;
        return { remove: jest.fn() };
      });
    jest
      .spyOn(camera, 'addHistogramListener')
      .mockReturnValue({ remove: jest.fn() });
    jest
      .spyOn(camera, 'addAudioInputsListener')
      .mockReturnValue({ remove: jest.fn() });

    return {
      emitBurst: (e: camera.BurstCaptureEvent) => burstListener?.(e),
    };
  }

  it('clamps Pro dials, manages AF-L/AE-L locks, and guards fixed-focus ultrawide & unsupported sensors', async () => {
    mockBridge();
    let latest!: ControllerSnapshot;
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;

    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <ControllerHarness
          onUpdate={c => {
            latest = c;
          }}
        />,
      );
    });

    await ReactTestRenderer.act(async () => {
      await latest.selectCaptureMode('PRO');
    });
    expect(camera.setStillCaptureConfig).toHaveBeenCalledWith({
      proPhotoMode: true,
    });

    // Clamping out-of-range Pro dials against S25 bounds
    await ReactTestRenderer.act(async () => {
      await latest.updateProControls({
        manualIso: 99999,
        manualShutterSpeedNs: 500_000_000,
        manualFocusDistanceDiopters: 25.0,
        colorTemperatureKelvin: 15000,
      });
    });
    expect(camera.setProControls).toHaveBeenLastCalledWith({
      isoMode: 'MANUAL',
      manualIso: 3200,
      shutterMode: 'MANUAL',
      manualShutterSpeedNs: 150_000_000,
      focusMode: 'MANUAL',
      manualFocusDistanceDiopters: 10.0,
      wbMode: 'MANUAL',
      colorTemperatureKelvin: 10000,
    });

    // AF-L and AE-L locks
    await ReactTestRenderer.act(async () => {
      await latest.toggleAfLock();
    });
    expect(camera.setProControls).toHaveBeenLastCalledWith({ afLocked: true });

    await ReactTestRenderer.act(async () => {
      await latest.toggleAeLock();
    });
    expect(camera.setProControls).toHaveBeenLastCalledWith({ aeLocked: true });

    // Switch to fixed-focus ultrawide (0.6x) -> manual focus, AF-L, and peaking are disabled/guarded
    await ReactTestRenderer.act(async () => {
      await latest.selectLensPreset(latest.lensPresets[0]);
    });
    expect(latest.activeCapabilities.isFixedFocus).toBe(true);
    expect(latest.activeCapabilities.supportsManualFocus).toBe(false);
    expect(latest.activeCapabilities.supportsAfLock).toBe(false);

    const setProCallsBeforeGuard = (camera.setProControls as jest.Mock).mock
      .calls.length;
    await ReactTestRenderer.act(async () => {
      await latest.toggleAfLock();
      await latest.toggleFocusPeaking();
    });
    expect(camera.setProControls).toHaveBeenCalledTimes(setProCallsBeforeGuard);
    expect(latest.monitoringStatus.focusPeakingEnabled).toBe(false);

    // Switch to standalone cameraId=2 (supportsManualSensor=false)
    await ReactTestRenderer.act(async () => {
      await latest.selectManualLensOption({
        id: 'uw_direct',
        label: 'UW',
        cameraId: '2',
        lensFacing: 'BACK',
        zoomRatio: 1.0,
        isFixedFocus: true,
      });
    });
    expect(camera.selectManualLens).toHaveBeenCalledWith({
      cameraId: '2',
      zoomRatio: 1.0,
    });
    expect(latest.activeCapabilities.supportsManualSensor).toBe(false);

    await ReactTestRenderer.act(async () => {
      await latest.updateProControls({ manualIso: 800 });
    });
    // manualIso should not be forwarded when supportsManualSensor is false
    expect(camera.setProControls).toHaveBeenLastCalledWith({});

    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });

  it('handles preset save/apply, burst lifecycle, and external audio routing in Video mode', async () => {
    const { emitBurst } = mockBridge();
    let latest!: ControllerSnapshot;
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;

    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <ControllerHarness
          onUpdate={c => {
            latest = c;
          }}
        />,
      );
    });

    // Save & Apply Preset
    await ReactTestRenderer.act(async () => {
      await latest.saveCurrentPreset('Night Street');
    });
    expect(camera.saveCurrentAsProPreset).toHaveBeenCalledWith('Night Street');
    expect(latest.presets).toHaveLength(1);

    await ReactTestRenderer.act(async () => {
      await latest.applyPreset('preset-1');
    });
    expect(camera.applyProPreset).toHaveBeenCalledWith('preset-1');
    expect(latest.captureMode).toBe('PRO');
    expect(latest.zoomRatio).toBe(3.0);
    expect(latest.aspectRatio).toBe('16:9');
    expect(latest.stillConfig.format).toBe('RAW');

    // Burst lifecycle
    await ReactTestRenderer.act(async () => {
      await latest.startBurst();
    });
    expect(camera.startBurstCapture).toHaveBeenCalledTimes(1);
    expect(latest.burstStatus.isActive).toBe(true);

    await ReactTestRenderer.act(async () => {
      emitBurst({
        burstId: 'burst-1',
        state: 'CAPTURING',
        cameraId: '0',
        lensFacing: 'BACK',
        captureFormat: 'RAW',
        isActive: true,
        framesCaptured: 3,
        framesSaved: 2,
        failedFrames: 0,
        inFlightCaptures: 1,
        inFlightSaves: 1,
        maxFrames: 10,
        timestampMs: 2000,
      });
    });
    expect(latest.burstStatus.framesCaptured).toBe(3);

    await ReactTestRenderer.act(async () => {
      await latest.stopBurst();
    });
    expect(camera.stopBurstCapture).toHaveBeenCalledTimes(1);
    expect(latest.burstStatus.isActive).toBe(false);
    expect(latest.latestCapture?.result.displayName).toBe('SHT_BURST_4.jpg');

    // Video mode & external audio input selection
    await ReactTestRenderer.act(async () => {
      await latest.selectCaptureMode('VIDEO');
      await latest.selectAudioInput('usb-9');
    });
    expect(camera.setPreferredAudioInput).toHaveBeenCalledWith('usb-9');
    expect(camera.setVideoConfig).toHaveBeenCalledWith({
      audioInputId: 'usb-9',
    });

    await ReactTestRenderer.act(async () => {
      await latest.triggerPrimaryCapture();
    });
    expect(camera.startVideoRecording).toHaveBeenCalledWith({
      enableAudio: true,
      rotationDegrees: 0,
      audioInputId: 'usb-9',
    });

    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });
});