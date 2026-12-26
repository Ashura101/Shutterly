import React from 'react';
import { PermissionsAndroid, Platform } from 'react-native';
import ReactTestRenderer from 'react-test-renderer';
import * as camera from '../../../native/camera';
import * as guided from '../../../native/guided';
import type {
  GuidedCaptureConfig,
  GuidedReference,
  GuidedSession,
} from '../../../native';
import { GuidedScreen } from '../GuidedScreen';

jest.mock(
  'react-native-safe-area-context',
  () => require('react-native-safe-area-context/jest/mock').default,
);

function reference(overrides: Partial<GuidedReference> = {}): GuidedReference {
  return {
    id: 'ref_1',
    title: 'Studio Light',
    imageUri: 'file:///managed/ref_1/source.jpg',
    thumbnailUri: 'file:///managed/ref_1/thumb.jpg',
    widthPx: 1200,
    heightPx: 1600,
    aspectRatio: 0.75,
    tags: [],
    analysisState: 'READY',
    signature: {
      schemaVersion: 1,
      confidence: 0.9,
      landmarkCount: 33,
      personMaskUri: 'file:///managed/ref_1/person_mask.png',
    },
    createdAtMs: 1,
    updatedAtMs: 2,
    ...overrides,
  };
}

const config: GuidedCaptureConfig = {
  autoCaptureEnabled: false,
  captureThreshold: 0.78,
  captureExitThreshold: 0.65,
  stabilityHoldMs: 800,
  countdownMs: 1500,
  cooldownMs: 3000,
  minPoseConfidence: 0.45,
  smoothingAlpha: 0.35,
  cueHysteresisRatio: 0.65,
  horizontalTolerance: 0.07,
  verticalTolerance: 0.07,
  scaleTolerance: 0.18,
};

const session: GuidedSession = {
  id: 'session_1',
  title: 'Guided Session',
  referenceIds: ['ref_1'],
  activeReferenceId: 'ref_1',
  attempts: [],
  status: 'ACTIVE',
  startedAtMs: 10,
  updatedAtMs: 20,
};

function setupMocks() {
  jest.spyOn(PermissionsAndroid, 'check').mockResolvedValue(true);
  jest.spyOn(PermissionsAndroid, 'request').mockResolvedValue(
    PermissionsAndroid.RESULTS.GRANTED,
  );
  jest.spyOn(camera, 'isNativeCameraAvailable').mockReturnValue(true);
  jest.spyOn(camera, 'startCameraPreview').mockImplementation(async options => ({
    isPreviewActive: true,
    activeCameraId: options?.lensFacing === 'FRONT' ? '1' : '0',
    lensFacing: options?.lensFacing === 'FRONT' ? 'FRONT' : 'BACK',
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
  jest
    .spyOn(camera, 'addCameraStateListener')
    .mockReturnValue({ remove: jest.fn() });

  jest.spyOn(guided, 'isNativeGuidedAvailable').mockReturnValue(true);
  jest
    .spyOn(guided, 'listGuidedReferences')
    .mockResolvedValue([reference()]);
  jest.spyOn(guided, 'getGuidedCaptureConfig').mockResolvedValue(config);
  jest
    .spyOn(guided, 'pickGuidedReferenceImage')
    .mockResolvedValue('content://picker/9');
  jest.spyOn(guided, 'importGuidedReference').mockResolvedValue(reference());
  jest
    .spyOn(guided, 'prepareGuidedReferenceCutout')
    .mockResolvedValue(reference());
  jest
    .spyOn(guided, 'updateGuidedReference')
    .mockResolvedValue(reference());
  jest.spyOn(guided, 'deleteGuidedReference').mockResolvedValue(true);
  jest
    .spyOn(guided, 'selectActiveGuidedReference')
    .mockResolvedValue(session);
  jest.spyOn(guided, 'startGuidedSession').mockResolvedValue(session);
  jest
    .spyOn(guided, 'stopGuidedSession')
    .mockResolvedValue({ ...session, status: 'COMPLETED' });
  jest
    .spyOn(guided, 'configureGuidedCapture')
    .mockImplementation(async patch => ({ ...config, ...patch }));
  jest.spyOn(guided, 'triggerManualGuidedCapture').mockResolvedValue(true);
  jest.spyOn(guided, 'getGuidedSessionAttempts').mockResolvedValue([]);
  jest
    .spyOn(guided, 'addGuidanceUpdatedListener')
    .mockReturnValue({ remove: jest.fn() });
  jest
    .spyOn(guided, 'addGuidedCaptureCompletedListener')
    .mockReturnValue({ remove: jest.fn() });
  jest
    .spyOn(guided, 'addGuidedSessionUpdatedListener')
    .mockReturnValue({ remove: jest.fn() });
}

describe('GuidedScreen', () => {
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

  it('renders preview, overlay, guidance HUD, library, and comparison flows', async () => {
    setupMocks();
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<GuidedScreen />);
      for (let i = 0; i < 8; i += 1) {
        await Promise.resolve();
      }
    });

    expect(
      renderer?.root.findByProps({ testID: 'guided-camera-preview' }),
    ).toBeDefined();
    expect(
      renderer?.root.findByProps({ testID: 'guided-reference-overlay-image' })
        .props.source,
    ).toEqual({ uri: 'file:///managed/ref_1/source.jpg' });
    expect(
      renderer?.root.findByProps({ testID: 'guided-active-reference-title' })
        .props.children,
    ).toBe('Studio Light');
    expect(
      renderer?.root.findAllByProps({ testID: 'guided-overlay-controls' }),
    ).toHaveLength(0);

    await ReactTestRenderer.act(async () => {
      renderer?.root.findByProps({ testID: 'guided-viewport' }).props.onLayout({
        nativeEvent: { layout: { width: 400, height: 800 } },
      });
      renderer?.root
        .findByProps({ testID: 'guided-toggle-overlay-controls-button' })
        .props.onPress();
    });
    const controls = renderer?.root.findByProps({
      testID: 'guided-overlay-controls',
    });
    expect(controls).toBeDefined();
    expect(controls?.props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          maxHeight: expect.any(Number),
        }),
      ]),
    );

    // Switch overlay to person cutout, rotate, then reset from the controls panel.
    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-overlay-mode-cutout-button' })
        .props.onPress();
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-reference-overlay-image' })
        .props.source,
    ).toEqual({ uri: 'file:///managed/ref_1/person_mask.png' });
    expect(
      renderer?.root.findByProps({ testID: 'guided-reference-overlay-image' })
        .props.accessibilityLabel,
    ).toBe('Person-only reference overlay');

    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-overlay-rotate-right-button' })
        .props.onPress();
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-reference-overlay-image' })
        .props.style,
    ).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          transform: expect.arrayContaining([{ rotate: '90deg' }]),
        }),
      ]),
    );

    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-overlay-reset-button' })
        .props.onPress();
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-reference-overlay-image' })
        .props.style,
    ).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          transform: expect.arrayContaining([{ rotate: '0deg' }]),
        }),
      ]),
    );

    // Open reference library and import from the picker.
    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-open-library-button' })
        .props.onPress();
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-reference-library-modal' }),
    ).toBeDefined();
    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-reference-import-button' })
        .props.onPress();
      for (let i = 0; i < 8; i += 1) {
        await Promise.resolve();
      }
    });
    expect(guided.pickGuidedReferenceImage).toHaveBeenCalledTimes(1);
    expect(guided.importGuidedReference).toHaveBeenCalledWith({
      sourceUri: 'content://picker/9',
    });

    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-reference-library-close' })
        .props.onPress();
    });

    // Start session, toggle auto-capture, and trigger manual capture.
    await ReactTestRenderer.act(async () => {
      await renderer?.root
        .findByProps({ testID: 'guided-start-session-button' })
        .props.onPress();
    });
    expect(guided.startGuidedSession).toHaveBeenCalled();
    expect(
      renderer?.root.findByProps({ testID: 'guided-stop-session-button' }),
    ).toBeDefined();

    await ReactTestRenderer.act(async () => {
      await renderer?.root
        .findByProps({ testID: 'guided-auto-capture-toggle' })
        .props.onPress();
      await renderer?.root
        .findByProps({ testID: 'guided-manual-shutter-button' })
        .props.onPress();
    });
    expect(guided.configureGuidedCapture).toHaveBeenCalledWith({
      autoCaptureEnabled: true,
    });
    expect(guided.triggerManualGuidedCapture).toHaveBeenCalledTimes(1);

    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-open-compare-button' })
        .props.onPress();
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-compare-modal' }),
    ).toBeDefined();
    expect(
      renderer?.root.findByProps({ testID: 'guided-compare-empty' }),
    ).toBeDefined();

    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });

  it('keeps the reference overlay available on both rear and front cameras', async () => {
    setupMocks();
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<GuidedScreen />);
      for (let i = 0; i < 8; i += 1) {
        await Promise.resolve();
      }
    });

    expect(
      renderer?.root.findByProps({ testID: 'guided-flip-camera-button' })
        .props.accessibilityLabel,
    ).toBe('Switch camera, currently back');
    expect(
      renderer?.root.findByProps({ testID: 'guided-reference-overlay-image' })
        .props.source,
    ).toEqual({ uri: 'file:///managed/ref_1/source.jpg' });

    await ReactTestRenderer.act(async () => {
      await renderer?.root
        .findByProps({ testID: 'guided-flip-camera-button' })
        .props.onPress();
      for (let i = 0; i < 8; i += 1) {
        await Promise.resolve();
      }
    });

    expect(camera.startCameraPreview).toHaveBeenLastCalledWith({
      lensFacing: 'FRONT',
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-flip-camera-button' })
        .props.accessibilityLabel,
    ).toBe('Switch camera, currently front');
    expect(
      renderer?.root.findByProps({ testID: 'guided-reference-overlay-image' })
        .props.source,
    ).toEqual({ uri: 'file:///managed/ref_1/source.jpg' });

    await ReactTestRenderer.act(async () => {
      await renderer?.root
        .findByProps({ testID: 'guided-flip-camera-button' })
        .props.onPress();
      for (let i = 0; i < 8; i += 1) {
        await Promise.resolve();
      }
    });

    expect(camera.startCameraPreview).toHaveBeenLastCalledWith({
      lensFacing: 'BACK',
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-reference-overlay-image' })
        .props.source,
    ).toEqual({ uri: 'file:///managed/ref_1/source.jpg' });

    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });

  it('renders an unavailable fallback when the guided engine is absent', async () => {
    jest.spyOn(PermissionsAndroid, 'check').mockResolvedValue(true);
    jest.spyOn(camera, 'isNativeCameraAvailable').mockReturnValue(true);
    jest.spyOn(guided, 'isNativeGuidedAvailable').mockReturnValue(false);
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<GuidedScreen />);
      for (let i = 0; i < 8; i += 1) {
        await Promise.resolve();
      }
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-permission-view' }),
    ).toBeDefined();
    expect(
      renderer?.root.findByProps({ testID: 'guided-permission-title' }).props
        .children,
    ).toBe('Guided Engine Unavailable');
    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });
});
