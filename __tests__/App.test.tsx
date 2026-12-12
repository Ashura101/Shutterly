import React from 'react';
import ReactTestRenderer from 'react-test-renderer';
import App from '../App';
import * as camera from '../src/native/camera';
import * as diagnostics from '../src/native/diagnostics';

jest.mock(
  'react-native-safe-area-context',
  () => require('react-native-safe-area-context/jest/mock').default,
);

describe('App foundation smoke test', () => {
  afterEach(() => {
    jest.restoreAllMocks();
  });

  it('renders Fabric preview container, diagnostics output, and camera capability matrix', async () => {
    jest
      .spyOn(diagnostics, 'isNativeDiagnosticsAvailable')
      .mockReturnValue(true);
    jest.spyOn(diagnostics, 'getRuntimeDiagnostics').mockResolvedValue({
      platform: 'android',
      manufacturer: 'samsung',
      model: 'SM-S931B',
      brand: 'samsung',
      device: 'pa1q',
      sdkInt: 35,
      osRelease: '15',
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
      sdkInt: 35,
      logicalCameraIdCount: 2,
      totalEnumeratedCameraCount: 4,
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
          physicalCameraIds: ['2', '5'],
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
          supportsUltraHighResolution: true,
          streamCapabilities: [],
          maxResolutionStreamCapabilities: [],
          manualSensor: {
            focusDistanceCalibration: 'APPROXIMATE',
            aeModes: ['ON'],
            afModes: ['CONTINUOUS_PICTURE'],
            awbModes: ['AUTO'],
            opticalStabilizationModes: ['ON'],
            videoStabilizationModes: ['ON'],
          },
          cameraXExtensions: [],
        },
      ],
    });

    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<App />);
    });

    const preview = renderer?.root.findByType('ShutterlyCameraPreview' as never);
    expect(preview).toBeDefined();
    expect(preview?.props.testID).toBe('fabric-preview-container');

    const diagnosticsOutput = renderer?.root.findByProps({
      testID: 'diagnostics-output',
    });
    expect(diagnosticsOutput).toBeDefined();

    const matrixOutput = renderer?.root.findByProps({
      testID: 'camera-matrix-output',
    });
    expect(matrixOutput).toBeDefined();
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

    const textNodes = renderer?.root
      .findAllByType('Text' as never)
      .map(node => node.props.children);
    expect(textNodes).toContain(
      'NativeDiagnostics TurboModule unavailable in current runtime.',
    );
    expect(textNodes).toContain(
      'NativeCamera TurboModule unavailable in current runtime.',
    );
  });

  it('renders captured smoke JPEG preview image after capture succeeds', async () => {
    jest
      .spyOn(diagnostics, 'isNativeDiagnosticsAvailable')
      .mockReturnValue(false);
    jest.spyOn(camera, 'isNativeCameraAvailable').mockReturnValue(true);
    jest.spyOn(camera, 'getCameraCapabilities').mockResolvedValue({
      generatedAtMs: 1700000000000,
      deviceManufacturer: 'samsung',
      deviceModel: 'SM-S931B',
      sdkInt: 36,
      logicalCameraIdCount: 1,
      totalEnumeratedCameraCount: 1,
      cameraXAvailable: true,
      cameraXExtensionsAvailable: true,
      cameras: [],
    });
    jest.spyOn(camera, 'captureSmokePhoto').mockResolvedValue({
      filePath: '/data/user/0/com.shutterly/cache/smoke_captures/test.jpg',
      fileSizeBytes: 512000,
      width: 4080,
      height: 3060,
      captureDurationMs: 240,
      cameraId: '0',
    });

    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<App />);
    });

    const captureButton = renderer?.root.findByProps({
      testID: 'smoke-capture-button',
    });
    await ReactTestRenderer.act(async () => {
      captureButton?.props.onPress();
    });

    const image = renderer?.root.findByProps({
      testID: 'smoke-capture-preview',
    });
    expect(image).toBeDefined();
    expect(image?.props.source).toEqual({
      uri: 'file:///data/user/0/com.shutterly/cache/smoke_captures/test.jpg',
    });
  });
});
