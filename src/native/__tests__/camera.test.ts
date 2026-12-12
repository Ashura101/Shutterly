import {
  captureSmokePhoto,
  getCameraCapabilities,
  isNativeCameraAvailable,
  normalizeCameraCapabilityMatrix,
  startCameraPreview,
  stopCameraPreview,
} from '../camera';
import { NativeBridgeUnavailableError } from '../diagnostics';
import type {
  CameraCapabilityMatrixPayload,
  Spec as NativeCameraSpec,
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
    }),
    stopPreview: jest.fn().mockResolvedValue({
      isPreviewActive: false,
      hasAttachedSurface: true,
      hasBoundImageCapture: false,
    }),
    captureSmokePhoto: jest.fn().mockResolvedValue({
      filePath: '/data/cache/smoke.jpg',
      fileSizeBytes: 512000,
      width: 4000,
      height: 3000,
      captureDurationMs: 220,
      cameraId: '0',
    }),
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
  });
});
