import React from 'react';
import { PermissionsAndroid, Platform } from 'react-native';
import ReactTestRenderer from 'react-test-renderer';
import * as camera from '../../../native/camera';
import * as diagnostics from '../../../native/diagnostics';
import { CameraScreen } from '../CameraScreen';

jest.mock(
  'react-native-safe-area-context',
  () => require('react-native-safe-area-context/jest/mock').default,
);

function buildMockMatrix(): camera.CameraCapabilityMatrix {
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
        capabilities: ['BACKWARD_COMPATIBLE', 'RAW'],
        supportsRaw: true,
        supportsManualSensor: true,
        supportsManualPostProcessing: true,
        supportsReadSensorSettings: true,
        supportsBurstCapture: true,
        supportsTenBitDynamicRange: true,
        supportsUltraHighResolution: false,
        streamCapabilities: [],
        maxResolutionStreamCapabilities: [],
        manualSensor: {
          focusDistanceCalibration: 'APPROXIMATE',
          minimumFocusDistanceDiopters: 10.0,
          exposureCompensationRange: { min: -20, max: 20 },
          exposureCompensationStep: 0.1,
          zoomRatioRange: { min: 0.6, max: 10.0 },
          aeModes: ['ON', 'ON_AUTO_FLASH', 'ON_ALWAYS_FLASH'],
          afModes: ['CONTINUOUS_PICTURE', 'AUTO'],
          awbModes: ['AUTO'],
          opticalStabilizationModes: ['ON'],
          videoStabilizationModes: ['ON'],
        },
        cameraXExtensions: [],
      },
      {
        cameraId: '1',
        listedInCameraIdList: true,
        isPhysicalOnly: false,
        parentLogicalIds: [],
        lensFacing: 'FRONT',
        hardwareLevel: 'FULL',
        isLogicalMultiCamera: false,
        physicalCameraIds: [],
        sensorOrientation: 270,
        focalLengthsMm: [3.3],
        aperturesFNumber: [2.2],
        capabilities: ['BACKWARD_COMPATIBLE'],
        supportsRaw: true,
        supportsManualSensor: true,
        supportsManualPostProcessing: true,
        supportsReadSensorSettings: true,
        supportsBurstCapture: true,
        supportsTenBitDynamicRange: true,
        supportsUltraHighResolution: false,
        streamCapabilities: [],
        maxResolutionStreamCapabilities: [],
        manualSensor: {
          focusDistanceCalibration: 'APPROXIMATE',
          minimumFocusDistanceDiopters: 5.0,
          exposureCompensationRange: { min: -20, max: 20 },
          exposureCompensationStep: 0.1,
          zoomRatioRange: { min: 1.0, max: 8.0 },
          aeModes: ['ON'],
          afModes: ['CONTINUOUS_PICTURE'],
          awbModes: ['AUTO'],
          opticalStabilizationModes: ['OFF'],
          videoStabilizationModes: ['ON'],
        },
        cameraXExtensions: [],
      },
    ],
  };
}

function setupCameraBridgeMocks() {
  jest.spyOn(camera, 'isNativeCameraAvailable').mockReturnValue(true);
  jest.spyOn(diagnostics, 'isNativeDiagnosticsAvailable').mockReturnValue(true);
  jest.spyOn(diagnostics, 'getRuntimeDiagnostics').mockResolvedValue({
    platform: 'android',
    manufacturer: 'samsung',
    model: 'SM-S931B',
    brand: 'samsung',
    device: 'pa1q',
    sdkInt: 36,
    osRelease: '16',
    supportedAbis: ['arm64-v8a'],
    appVersion: '1.0',
    buildType: 'debug',
    newArchEnabled: true,
    runtimeTimestampMs: 1700000000000,
    echo: 'shutterly-ping',
  });
  jest
    .spyOn(camera, 'getCameraCapabilities')
    .mockResolvedValue(buildMockMatrix());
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
    activeCameraId: opts?.lensFacing === 'FRONT' ? '1' : '0',
    lensFacing: opts?.lensFacing ?? 'BACK',
    hasAttachedSurface: true,
    hasBoundImageCapture: true,
    hasBoundVideoCapture: true,
    sessionState: 'PREVIEWING',
  }));
  jest.spyOn(camera, 'stopCameraPreview').mockResolvedValue({
    isPreviewActive: false,
    hasAttachedSurface: false,
    hasBoundImageCapture: false,
    sessionState: 'IDLE',
  });
  jest.spyOn(camera, 'setCameraFlashMode').mockImplementation(async mode => ({
    cameraId: '0',
    requestedMode: mode,
    activeMode: mode,
    hasFlashUnit: true,
    isTorchEnabled: mode === 'TORCH',
  }));
  jest.spyOn(camera, 'setCameraAspectRatio').mockResolvedValue({
    isPreviewActive: true,
    activeCameraId: '0',
    lensFacing: 'BACK',
    hasAttachedSurface: true,
    hasBoundImageCapture: true,
    sessionState: 'PREVIEWING',
  });
  jest.spyOn(camera, 'setCameraZoomRatio').mockImplementation(async zoom => ({
    cameraId: '0',
    zoomRatio: zoom,
    linearZoom: 0.25,
    minZoomRatio: 0.6,
    maxZoomRatio: 10.0,
    isFixedFocus: zoom < 1.0,
  }));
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
}

describe('CameraScreen', () => {
  const originalPlatformOs = Platform.OS;

  beforeEach(() => {
    Object.defineProperty(Platform, 'OS', {
      configurable: true,
      value: 'android',
    });
  });

  afterEach(() => {
    Object.defineProperty(Platform, 'OS', {
      configurable: true,
      value: originalPlatformOs,
    });
    jest.useRealTimers();
    jest.restoreAllMocks();
  });

  it('renders permission-denied fallback and recovers when CAMERA is granted', async () => {
    setupCameraBridgeMocks();
    const checkMock = jest
      .spyOn(PermissionsAndroid, 'check')
      .mockResolvedValue(false);
    const requestMock = jest
      .spyOn(PermissionsAndroid, 'request')
      .mockResolvedValueOnce(PermissionsAndroid.RESULTS.DENIED)
      .mockResolvedValueOnce(PermissionsAndroid.RESULTS.GRANTED);

    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<CameraScreen />);
    });

    expect(checkMock).toHaveBeenCalled();
    expect(
      renderer?.root.findByProps({ testID: 'camera-permission-fallback' }),
    ).toBeDefined();

    const grantBtn = renderer?.root.findByProps({
      testID: 'grant-camera-permission-button',
    });
    await ReactTestRenderer.act(async () => {
      await grantBtn?.props.onPress();
    });

    expect(requestMock).toHaveBeenCalledTimes(2);
    expect(
      renderer?.root.findByProps({ testID: 'primary-camera-preview' }),
    ).toBeDefined();
    expect(camera.startCameraPreview).toHaveBeenCalledWith({
      cameraId: undefined,
      lensFacing: 'BACK',
    });

    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });

  it('cycles top utility bar controls, toggles overlays, and opens diagnostics modal', async () => {
    setupCameraBridgeMocks();
    jest.spyOn(PermissionsAndroid, 'check').mockResolvedValue(true);

    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<CameraScreen />);
    });

    const viewport = renderer?.root.findByProps({ testID: 'camera-viewport' });
    await ReactTestRenderer.act(async () => {
      viewport?.props.onLayout({
        nativeEvent: { layout: { width: 400, height: 800 } },
      });
    });

    // Flash cycle: OFF -> AUTO
    await ReactTestRenderer.act(async () => {
      await renderer?.root
        .findByProps({ testID: 'top-flash-button' })
        .props.onPress();
    });
    expect(camera.setCameraFlashMode).toHaveBeenCalledWith('AUTO');

    // Timer cycle: 0 -> 3 -> 10 -> 0
    await ReactTestRenderer.act(async () => {
      await renderer?.root
        .findByProps({ testID: 'top-timer-button' })
        .props.onPress();
    });
    expect(camera.updateCameraPreferences).toHaveBeenCalledWith({
      timerSeconds: 3,
    });

    // Aspect cycle: 4:3 -> 16:9
    await ReactTestRenderer.act(async () => {
      await renderer?.root
        .findByProps({ testID: 'top-aspect-button' })
        .props.onPress();
    });
    expect(camera.setCameraAspectRatio).toHaveBeenCalledWith('16:9');

    // Grid & Level overlay toggles
    await ReactTestRenderer.act(async () => {
      await renderer?.root
        .findByProps({ testID: 'top-grid-button' })
        .props.onPress();
      await renderer?.root
        .findByProps({ testID: 'top-level-button' })
        .props.onPress();
    });
    expect(
      renderer?.root.findByProps({ testID: 'viewfinder-grid-overlay' }),
    ).toBeDefined();
    expect(
      renderer?.root.findByProps({ testID: 'viewfinder-level-overlay' }),
    ).toBeDefined();

    // Open Diagnostics & Settings modal
    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'top-diagnostics-button' })
        .props.onPress();
    });
    expect(
      renderer?.root.findByProps({ testID: 'diagnostics-output' }),
    ).toBeDefined();
    expect(
      renderer?.root.findByProps({ testID: 'camera-matrix-output' }),
    ).toBeDefined();

    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });

  it('captures photo, updates thumbnail preview, and handles countdown timer', async () => {
    jest.useFakeTimers();
    setupCameraBridgeMocks();
    jest.spyOn(PermissionsAndroid, 'check').mockResolvedValue(true);
    jest.spyOn(camera, 'capturePhoto').mockResolvedValue({
      mediaUri: 'content://media/external/images/media/101',
      thumbnailUri: 'file:///cache/thumbnails/SHT_101_thumb.jpg',
      thumbnailWidth: 360,
      thumbnailHeight: 270,
      displayName: 'SHT_101.jpg',
      relativePath: 'Pictures/Shutterly',
      fileSizeBytes: 2400000,
      width: 4080,
      height: 3060,
      captureDurationMs: 280,
      capturedAtMs: 1765539679000,
      cameraId: '0',
      lensFacing: 'BACK',
      aspectRatio: '4:3',
      flashMode: 'OFF',
      exif: { orientation: 1, rotationDegrees: 0 },
    });

    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<CameraScreen />);
    });

    const viewport = renderer?.root.findByProps({ testID: 'camera-viewport' });
    await ReactTestRenderer.act(async () => {
      viewport?.props.onLayout({
        nativeEvent: { layout: { width: 400, height: 800 } },
      });
    });

    // Select 3x preset
    await ReactTestRenderer.act(async () => {
      await renderer?.root
        .findByProps({ testID: 'lens-preset-tele_3x' })
        .props.onPress();
    });
    expect(camera.setCameraZoomRatio).toHaveBeenCalledWith(3, {
      range: { min: 0.6, max: 10.0 },
    });

    // Enable 3s timer
    await ReactTestRenderer.act(async () => {
      await renderer?.root
        .findByProps({ testID: 'top-timer-button' })
        .props.onPress();
    });

    // Trigger shutter -> starts 3s countdown
    await ReactTestRenderer.act(async () => {
      renderer?.root.findByProps({ testID: 'shutter-button' }).props.onPress();
    });
    expect(
      renderer?.root.findByProps({ testID: 'countdown-value' }).props.children,
    ).toBe(3);

    // Advance 3 seconds to fire capturePhoto
    await ReactTestRenderer.act(async () => {
      jest.advanceTimersByTime(3000);
    });
    await ReactTestRenderer.act(async () => {
      await Promise.resolve();
    });

    expect(camera.capturePhoto).toHaveBeenCalledTimes(1);
    const thumbImg = renderer?.root.findByProps({
      testID: 'latest-capture-thumbnail-image',
    });
    expect(thumbImg?.props.source).toEqual({
      uri: 'file:///cache/thumbnails/SHT_101_thumb.jpg',
    });

    // Open latest capture modal
    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'latest-capture-thumbnail' })
        .props.onPress();
    });
    expect(
      renderer?.root.findByProps({ testID: 'latest-capture-modal-image' }),
    ).toBeDefined();

    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });

  it('requests RECORD_AUDIO on Video mode, falls back cleanly if denied, and runs record/pause/resume/stop', async () => {
    setupCameraBridgeMocks();
    jest
      .spyOn(PermissionsAndroid, 'check')
      .mockImplementation(async permission => {
        return permission === PermissionsAndroid.PERMISSIONS.CAMERA;
      });
    jest
      .spyOn(PermissionsAndroid, 'request')
      .mockResolvedValue(PermissionsAndroid.RESULTS.DENIED);

    jest.spyOn(camera, 'startVideoRecording').mockResolvedValue({
      state: 'RECORDING',
      cameraId: '0',
      lensFacing: 'BACK',
      isRecording: true,
      isPaused: false,
      hasAudio: false,
      audioPermissionGranted: false,
      mutedFallback: true,
      elapsedDurationMs: 0,
      bytesWritten: 0,
    });
    jest.spyOn(camera, 'pauseVideoRecording').mockResolvedValue({
      state: 'PAUSED',
      cameraId: '0',
      lensFacing: 'BACK',
      isRecording: true,
      isPaused: true,
      hasAudio: false,
      audioPermissionGranted: false,
      mutedFallback: true,
      elapsedDurationMs: 2500,
      bytesWritten: 512000,
    });
    jest.spyOn(camera, 'resumeVideoRecording').mockResolvedValue({
      state: 'RECORDING',
      cameraId: '0',
      lensFacing: 'BACK',
      isRecording: true,
      isPaused: false,
      hasAudio: false,
      audioPermissionGranted: false,
      mutedFallback: true,
      elapsedDurationMs: 2600,
      bytesWritten: 520000,
    });
    jest.spyOn(camera, 'stopVideoRecording').mockResolvedValue({
      mediaUri: 'content://media/external/video/media/77',
      thumbnailUri: 'file:///cache/thumbnails/SHT_77_thumb.jpg',
      thumbnailWidth: 360,
      thumbnailHeight: 202,
      displayName: 'SHT_77.mp4',
      relativePath: 'Movies/Shutterly',
      fileSizeBytes: 3100000,
      width: 1920,
      height: 1080,
      durationMs: 4200,
      hasAudio: false,
      audioPermissionGranted: false,
      mutedFallback: true,
      recordedAtMs: 1765539679000,
      cameraId: '0',
      lensFacing: 'BACK',
    });

    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<CameraScreen />);
    });

    // Switch to VIDEO mode -> triggers RECORD_AUDIO request & shows silent banner
    await ReactTestRenderer.act(async () => {
      await renderer?.root
        .findByProps({ testID: 'mode-video-button' })
        .props.onPress();
    });
    expect(
      renderer?.root.findByProps({ testID: 'silent-video-banner' }),
    ).toBeDefined();

    // Start recording
    await ReactTestRenderer.act(async () => {
      await renderer?.root
        .findByProps({ testID: 'shutter-button' })
        .props.onPress();
    });
    expect(camera.startVideoRecording).toHaveBeenCalledWith({
      enableAudio: false,
      rotationDegrees: 0,
    });
    expect(
      renderer?.root.findByProps({ testID: 'recording-timer-pill' }),
    ).toBeDefined();
    expect(
      renderer?.root.findByProps({ testID: 'recording-muted-badge' }),
    ).toBeDefined();

    // Pause -> Resume -> Stop
    await ReactTestRenderer.act(async () => {
      await renderer?.root
        .findByProps({ testID: 'record-pause-resume-button' })
        .props.onPress();
    });
    expect(camera.pauseVideoRecording).toHaveBeenCalledTimes(1);

    await ReactTestRenderer.act(async () => {
      await renderer?.root
        .findByProps({ testID: 'record-pause-resume-button' })
        .props.onPress();
    });
    expect(camera.resumeVideoRecording).toHaveBeenCalledTimes(1);

    await ReactTestRenderer.act(async () => {
      await renderer?.root
        .findByProps({ testID: 'shutter-button' })
        .props.onPress();
    });
    expect(camera.stopVideoRecording).toHaveBeenCalledTimes(1);

    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });

  it('shows tap-to-focus reticle with inline EV slider and handles flip camera', async () => {
    setupCameraBridgeMocks();
    jest.spyOn(PermissionsAndroid, 'check').mockResolvedValue(true);
    jest.spyOn(camera, 'focusCameraAtPoint').mockResolvedValue({
      cameraId: '0',
      state: 'LOCKED',
      normalizedX: 0.5,
      normalizedY: 0.5,
      isFixedFocus: false,
      isFocusSuccessful: true,
      aeMetered: true,
    });
    jest.spyOn(camera, 'setCameraExposureCompensation').mockResolvedValue({
      cameraId: '0',
      exposureCompensationIndex: 5,
      minIndex: -20,
      maxIndex: 20,
      stepEv: 0.1,
      exposureCompensationEv: 0.5,
      isSupported: true,
    });

    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<CameraScreen />);
    });

    const viewport = renderer?.root.findByProps({ testID: 'camera-viewport' });
    await ReactTestRenderer.act(async () => {
      viewport?.props.onLayout({
        nativeEvent: { layout: { width: 400, height: 800 } },
      });
    });

    const createTouchEvent = (
      locationX: number,
      locationY: number,
      touches: Array<{ pageX: number; pageY: number }> = [],
    ) => ({
      nativeEvent: { locationX, locationY, touches },
      touchHistory: {
        touchBank: [],
        numberActiveTouches: touches.length,
        indexOfSingleActiveTouch: 0,
        mostRecentTimeStamp: Date.now(),
      },
    });

    const gestureSurface = renderer?.root.findByProps({
      testID: 'viewfinder-gesture-surface',
    });
    await ReactTestRenderer.act(async () => {
      gestureSurface?.props.onResponderGrant(createTouchEvent(200, 400));
      await gestureSurface?.props.onResponderRelease(
        createTouchEvent(200, 400),
      );
    });

    expect(camera.focusCameraAtPoint).toHaveBeenCalled();
    expect(
      renderer?.root.findByProps({ testID: 'tap-focus-reticle' }),
    ).toBeDefined();
    expect(
      renderer?.root.findByProps({ testID: 'inline-ev-slider' }),
    ).toBeDefined();

    // Drag inline EV slider (track children must ignore pointer events so locationX stays track-relative)
    const evTrack = renderer?.root.findByProps({
      testID: 'inline-ev-track-area',
    });
    const nonInteractiveTrack = evTrack?.findAll(
      node =>
        node.props.pointerEvents === 'none' ||
        (Array.isArray(node.props.style)
          ? node.props.style.some(
              (s: unknown) =>
                typeof s === 'object' &&
                s !== null &&
                (s as { pointerEvents?: string }).pointerEvents === 'none',
            )
          : (node.props.style as { pointerEvents?: string } | undefined)
              ?.pointerEvents === 'none'),
    );
    expect(nonInteractiveTrack?.length).toBeGreaterThan(0);
    await ReactTestRenderer.act(async () => {
      evTrack?.props.onResponderGrant(createTouchEvent(66, 10));
      evTrack?.props.onResponderMove(createTouchEvent(90, 10));
      evTrack?.props.onResponderRelease(createTouchEvent(116, 10));
    });
    expect(camera.setCameraExposureCompensation).toHaveBeenCalledWith(15, {
      range: { min: -20, max: 20 },
    });

    // Two-finger pinch-to-zoom gesture on viewfinder
    await ReactTestRenderer.act(async () => {
      gestureSurface?.props.onResponderGrant(
        createTouchEvent(200, 400, [
          { pageX: 150, pageY: 400 },
          { pageX: 250, pageY: 400 },
        ]),
      );
      gestureSurface?.props.onResponderMove(
        createTouchEvent(200, 400, [
          { pageX: 100, pageY: 400 },
          { pageX: 300, pageY: 400 },
        ]),
      );
      gestureSurface?.props.onResponderRelease(createTouchEvent(200, 400, []));
    });
    expect(camera.setCameraZoomRatio).toHaveBeenCalledWith(2, {
      range: { min: 0.6, max: 10.0 },
    });

    // Flip camera to FRONT (flash unit becomes disabled)
    await ReactTestRenderer.act(async () => {
      await renderer?.root
        .findByProps({ testID: 'flip-camera-button' })
        .props.onPress();
    });
    expect(camera.startCameraPreview).toHaveBeenLastCalledWith({
      cameraId: undefined,
      lensFacing: 'FRONT',
    });
    const flashBtn = renderer?.root.findByProps({ testID: 'top-flash-button' });
    expect(flashBtn?.props.disabled).toBe(true);

    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });
});
