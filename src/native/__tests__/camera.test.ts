import {
  addCameraStateListener,
  addFocusStateListener,
  addZoomChangedListener,
  cancelCameraFocus,
  captureSmokePhoto,
  clampExposureCompensationIndex,
  clampFocusPoint,
  clampLinearZoom,
  clampZoomRatio,
  focusCameraAtPoint,
  getCameraCapabilities,
  isNativeCameraAvailable,
  normalizeCameraCapabilityMatrix,
  setCameraExposureCompensation,
  setCameraFlashMode,
  setCameraLinearZoom,
  setCameraZoomRatio,
  startCameraPreview,
  stopCameraPreview,
} from '../camera';
import { NativeBridgeUnavailableError } from '../diagnostics';
import type {
  CameraCapabilityMatrixPayload,
  CameraStateChangedEventPayload,
  FocusStateChangedEventPayload,
  Spec as NativeCameraSpec,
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
    onCameraStateChanged: jest.fn().mockReturnValue({ remove: jest.fn() }),
    onFocusStateChanged: jest.fn().mockReturnValue({ remove: jest.fn() }),
    onZoomChanged: jest.fn().mockReturnValue({ remove: jest.fn() }),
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
    expect(() => addCameraStateListener(() => {}, null)).toThrow(
      NativeBridgeUnavailableError,
    );
    expect(() => addFocusStateListener(() => {}, null)).toThrow(
      NativeBridgeUnavailableError,
    );
    expect(() => addZoomChangedListener(() => {}, null)).toThrow(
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
});
