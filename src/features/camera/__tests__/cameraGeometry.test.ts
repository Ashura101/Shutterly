import type { CameraCapabilityMatrix } from '../../../native';
import {
  computePinchZoomRatio,
  computeTouchDistance,
  computeViewfinderFrame,
  cycleAspectRatio,
  cycleFlashMode,
  cycleTimerSeconds,
  formatZoomChipLabel,
  mapTapToNormalizedPoint,
} from '../cameraGeometry';
import {
  deriveLensPresets,
  resolveActiveCameraCapabilities,
  selectActivePresetId,
} from '../cameraCapabilities';

function createS25Matrix(): CameraCapabilityMatrix {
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
          minimumFocusDistanceDiopters: 0.0,
          exposureCompensationRange: { min: -20, max: 20 },
          exposureCompensationStep: 0.1,
          zoomRatioRange: { min: 1.0, max: 8.0 },
          aeModes: ['ON', 'ON_AUTO_FLASH'],
          afModes: ['OFF'],
          awbModes: ['AUTO'],
          opticalStabilizationModes: ['OFF'],
          videoStabilizationModes: ['ON'],
        },
        cameraXExtensions: [],
      },
    ],
  };
}

describe('cameraGeometry & cameraCapabilities', () => {
  it('computes centered viewfinder frame for full, 4:3, 16:9, and 1:1', () => {
    expect(computeViewfinderFrame(400, 800, 'full')).toEqual({
      left: 0,
      top: 0,
      width: 400,
      height: 800,
    });
    expect(computeViewfinderFrame(400, 800, '4:3')).toEqual({
      left: 0,
      top: 134,
      width: 400,
      height: 533,
    });
    expect(computeViewfinderFrame(400, 800, '1:1')).toEqual({
      left: 0,
      top: 200,
      width: 400,
      height: 400,
    });
    expect(computeViewfinderFrame(400, 800, '16:9')).toEqual({
      left: 0,
      top: 45,
      width: 400,
      height: 711,
    });
  });

  it('maps taps inside viewfinder frame to [0..1] and ignores out-of-frame taps', () => {
    const frame = { left: 0, top: 200, width: 400, height: 400 };
    expect(mapTapToNormalizedPoint(200, 400, frame)).toEqual({
      x: 0.5,
      y: 0.5,
    });
    expect(mapTapToNormalizedPoint(0, 200, frame)).toEqual({ x: 0, y: 0 });
    expect(mapTapToNormalizedPoint(200, 100, frame)).toBeNull();
    expect(mapTapToNormalizedPoint(200, 650, frame)).toBeNull();
  });

  it('computes pinch distance and clamped zoom ratio', () => {
    expect(computeTouchDistance(0, 0, 3, 4)).toBe(5);
    expect(
      computePinchZoomRatio(1.0, 100, 250, { min: 0.6, max: 10.0 }),
    ).toBe(2.5);
    expect(
      computePinchZoomRatio(2.0, 100, 10, { min: 0.6, max: 10.0 }),
    ).toBe(0.6);
    expect(
      computePinchZoomRatio(5.0, 100, 400, { min: 0.6, max: 10.0 }),
    ).toBe(10.0);
  });

  it('cycles aspect ratio, timer, and flash modes cleanly', () => {
    expect(cycleAspectRatio('4:3')).toBe('16:9');
    expect(cycleAspectRatio('16:9')).toBe('1:1');
    expect(cycleAspectRatio('1:1')).toBe('4:3');

    expect(cycleTimerSeconds(0)).toBe(3);
    expect(cycleTimerSeconds(3)).toBe(10);
    expect(cycleTimerSeconds(10)).toBe(0);

    expect(cycleFlashMode('OFF', 'PHOTO', true)).toBe('AUTO');
    expect(cycleFlashMode('AUTO', 'PHOTO', true)).toBe('ON');
    expect(cycleFlashMode('ON', 'PHOTO', true)).toBe('TORCH');
    expect(cycleFlashMode('TORCH', 'PHOTO', true)).toBe('OFF');
    expect(cycleFlashMode('OFF', 'VIDEO', true)).toBe('TORCH');
    expect(cycleFlashMode('TORCH', 'VIDEO', true)).toBe('OFF');
    expect(cycleFlashMode('AUTO', 'PHOTO', false)).toBe('OFF');

    expect(formatZoomChipLabel(0.6)).toBe('0.6×');
    expect(formatZoomChipLabel(1.0)).toBe('1×');
    expect(formatZoomChipLabel(2.36)).toBe('2.4×');
  });

  it('derives S25 lens presets and fixed-focus state for ultrawide zoom', () => {
    const matrix = createS25Matrix();
    const rearPresets = deriveLensPresets(matrix, 'BACK');
    expect(rearPresets.map(p => p.label)).toEqual(['0.6×', '1×', '3×']);
    expect(rearPresets[0].isFixedFocus).toBe(true);
    expect(rearPresets[1].isDefault).toBe(true);

    const frontPresets = deriveLensPresets(matrix, 'FRONT');
    expect(frontPresets.map(p => p.label)).toEqual(['1×']);
    expect(frontPresets[0].targetCameraId).toBe('1');

    expect(selectActivePresetId(rearPresets, '0', 0.6)).toBe('ultrawide');
    expect(selectActivePresetId(rearPresets, '0', 1.0)).toBe('wide');
    expect(selectActivePresetId(rearPresets, '0', 2.4)).toBeNull();

    const uwCaps = resolveActiveCameraCapabilities(matrix, '0', 'BACK', 0.6);
    expect(uwCaps.isFixedFocus).toBe(true);
    expect(uwCaps.hasFlashUnit).toBe(true);

    const frontCaps = resolveActiveCameraCapabilities(matrix, '1', 'FRONT', 1.0);
    expect(frontCaps.hasFlashUnit).toBe(false);
    expect(frontCaps.supportsAutoFocus).toBe(true);
  });
});
