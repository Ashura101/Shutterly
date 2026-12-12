import React from 'react';
import { PermissionsAndroid, Platform } from 'react-native';
import ReactTestRenderer from 'react-test-renderer';
import App from '../App';
import * as camera from '../src/native/camera';
import * as diagnostics from '../src/native/diagnostics';

jest.mock(
  'react-native-safe-area-context',
  () => require('react-native-safe-area-context/jest/mock').default,
);

describe('App primary camera entrypoint', () => {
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
    jest.restoreAllMocks();
  });

  it('launches primary camera experience and keeps M0 Diagnostics reachable from top bar', async () => {
    jest.spyOn(PermissionsAndroid, 'check').mockResolvedValue(true);
    jest
      .spyOn(diagnostics, 'isNativeDiagnosticsAvailable')
      .mockReturnValue(true);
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

    jest.spyOn(camera, 'isNativeCameraAvailable').mockReturnValue(true);
    jest.spyOn(camera, 'getCameraCapabilities').mockResolvedValue({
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
            zoomRatioRange: { min: 0.6, max: 10.0 },
            aeModes: ['ON', 'ON_AUTO_FLASH'],
            afModes: ['CONTINUOUS_PICTURE'],
            awbModes: ['AUTO'],
            opticalStabilizationModes: ['ON'],
            videoStabilizationModes: ['ON'],
          },
          cameraXExtensions: [],
        },
      ],
    });
    jest.spyOn(camera, 'getCameraPreferences').mockResolvedValue({
      lensFacing: 'BACK',
      aspectRatio: '4:3',
      timerSeconds: 0,
      flashMode: 'OFF',
      gridEnabled: false,
      levelEnabled: false,
    });
    jest.spyOn(camera, 'startCameraPreview').mockResolvedValue({
      isPreviewActive: true,
      activeCameraId: '0',
      lensFacing: 'BACK',
      hasAttachedSurface: true,
      hasBoundImageCapture: true,
      hasBoundVideoCapture: true,
      sessionState: 'PREVIEWING',
    });
    jest.spyOn(camera, 'stopCameraPreview').mockResolvedValue({
      isPreviewActive: false,
      hasAttachedSurface: false,
      hasBoundImageCapture: false,
      sessionState: 'IDLE',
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

    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<App />);
    });

    const preview = renderer?.root.findByType('ShutterlyCameraPreview' as never);
    expect(preview).toBeDefined();
    expect(preview?.props.testID).toBe('primary-camera-preview');
    expect(preview?.props.implementationMode).toBe('performance');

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

  it('renders unavailable states gracefully when native modules are absent', async () => {
    jest
      .spyOn(diagnostics, 'isNativeDiagnosticsAvailable')
      .mockReturnValue(false);
    jest.spyOn(camera, 'isNativeCameraAvailable').mockReturnValue(false);

    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<App />);
    });

    expect(
      renderer?.root.findByProps({ testID: 'camera-permission-fallback' }),
    ).toBeDefined();

    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'fallback-open-diagnostics-button' })
        .props.onPress();
    });

    const textNodes = renderer?.root
      .findAllByType('Text' as never)
      .map(node => node.props.children);
    expect(textNodes).toContain(
      'NativeDiagnostics TurboModule unavailable in current runtime.',
    );
    expect(textNodes).toContain(
      'NativeCamera TurboModule unavailable in current runtime.',
    );

    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });
});
