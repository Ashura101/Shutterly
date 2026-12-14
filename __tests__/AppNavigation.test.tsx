import React from 'react';
import { PermissionsAndroid, Platform } from 'react-native';
import ReactTestRenderer from 'react-test-renderer';
import App from '../App';
import * as camera from '../src/native/camera';
import * as diagnostics from '../src/native/diagnostics';
import * as guided from '../src/native/guided';
import { AppModeSwitcher } from '../src/shared';

jest.mock(
  'react-native-safe-area-context',
  () => require('react-native-safe-area-context/jest/mock').default,
);

describe('App top-level mode navigation', () => {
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

  it('switches between Camera/Pro and Guided Photography without cross-feature imports', async () => {
    jest.spyOn(PermissionsAndroid, 'check').mockResolvedValue(true);
    jest.spyOn(diagnostics, 'isNativeDiagnosticsAvailable').mockReturnValue(false);
    jest.spyOn(camera, 'isNativeCameraAvailable').mockReturnValue(true);
    jest.spyOn(camera, 'getCameraCapabilities').mockResolvedValue({
      generatedAtMs: 0,
      deviceManufacturer: 'samsung',
      deviceModel: 'SM-S931B',
      sdkInt: 36,
      logicalCameraIdCount: 0,
      totalEnumeratedCameraCount: 0,
      cameraXAvailable: true,
      cameraXExtensionsAvailable: false,
      cameras: [],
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
    jest.spyOn(guided, 'isNativeGuidedAvailable').mockReturnValue(false);

    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<App />);
    });
    expect(
      renderer?.root.findAllByProps({ testID: 'guided-screen' }),
    ).toHaveLength(0);
    expect(
      renderer?.root.findByProps({ testID: 'app-mode-camera-button' }).props
        .accessibilityState.selected,
    ).toBe(true);

    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'app-mode-guided-button' })
        .props.onPress();
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-screen' }),
    ).toBeDefined();
    expect(
      renderer?.root.findByProps({ testID: 'guided-permission-title' }).props
        .children,
    ).toBe('Guided Engine Unavailable');

    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'app-mode-camera-button' })
        .props.onPress();
    });
    expect(
      renderer?.root.findByProps({ testID: 'primary-camera-preview' }),
    ).toBeDefined();

    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });

  it('exposes a shared AppModeSwitcher component', async () => {
    const onSelect = jest.fn();
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <AppModeSwitcher mode="CAMERA" onSelectMode={onSelect} />,
      );
    });
    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'app-mode-guided-button' })
        .props.onPress();
    });
    expect(onSelect).toHaveBeenCalledWith('GUIDED');
    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });
});
