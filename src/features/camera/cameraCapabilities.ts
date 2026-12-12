import {
  type CameraCapabilityMatrix,
  type CameraDeviceCapability,
  type CameraLensFacing,
  type CameraWhiteBalanceMode,
  type StillCaptureFormat,
} from '../../native';
import type {
  ActiveCameraCapabilities,
  LensPresetOption,
  ManualLensOption,
} from './types';

const ULTRAWIDE_ZOOM = 0.6;
const TELE_3X_ZOOM = 3.0;
const ZOOM_MATCH_EPSILON = 0.08;

const KNOWN_AWB_MODES: ReadonlyArray<CameraWhiteBalanceMode> = [
  'AUTO',
  'INCANDESCENT',
  'FLUORESCENT',
  'WARM_FLUORESCENT',
  'DAYLIGHT',
  'CLOUDY_DAYLIGHT',
  'TWILIGHT',
  'SHADE',
];

/**
 * Derives UI lens/zoom presets (`0.6×`, `1×`, `3×` rear; `1×` front) from the runtime
 * `CameraCapabilityMatrix`, mirroring `CameraCapabilityRegistry` on Android.
 */
export function deriveLensPresets(
  matrix: CameraCapabilityMatrix | null,
  lensFacing: CameraLensFacing,
): LensPresetOption[] {
  if (!matrix || matrix.cameras.length === 0) {
    return lensFacing === 'FRONT'
      ? [
          {
            id: 'front',
            label: '1×',
            zoomRatio: 1.0,
            isDefault: true,
            isFixedFocus: false,
          },
        ]
      : [
          {
            id: 'wide',
            label: '1×',
            zoomRatio: 1.0,
            isDefault: true,
            isFixedFocus: false,
          },
        ];
  }

  const listed = matrix.cameras.filter(
    c => c.listedInCameraIdList && c.lensFacing.toUpperCase() === lensFacing,
  );

  if (lensFacing === 'FRONT') {
    const primaryFront = selectPrimaryFront(listed);
    if (!primaryFront) {
      return [
        {
          id: 'front',
          label: '1×',
          zoomRatio: 1.0,
          isDefault: true,
          isFixedFocus: false,
        },
      ];
    }
    const range = primaryFront.manualSensor.zoomRatioRange ?? { min: 1.0, max: 1.0 };
    return [
      {
        id: 'front',
        label: '1×',
        targetCameraId: primaryFront.cameraId,
        zoomRatio: Math.min(range.max, Math.max(range.min, 1.0)),
        isDefault: true,
        isFixedFocus: isDeviceFixedFocus(primaryFront),
      },
    ];
  }

  const primaryRear = selectPrimaryRear(listed);
  if (!primaryRear) {
    return [
      {
        id: 'wide',
        label: '1×',
        zoomRatio: 1.0,
        isDefault: true,
        isFixedFocus: false,
      },
    ];
  }

  const presets: LensPresetOption[] = [];
  const zoomRange = primaryRear.manualSensor.zoomRatioRange ?? {
    min: 1.0,
    max: 1.0,
  };

  if (zoomRange.min <= ULTRAWIDE_ZOOM + 0.05) {
    const ultrawideSub = findUltrawideSubCamera(primaryRear, matrix.cameras);
    presets.push({
      id: 'ultrawide',
      label: '0.6×',
      targetCameraId: primaryRear.cameraId,
      zoomRatio: Math.max(ULTRAWIDE_ZOOM, zoomRange.min),
      isDefault: false,
      isFixedFocus:
        isDeviceFixedFocus(primaryRear) ||
        (ultrawideSub ? isDeviceFixedFocus(ultrawideSub) : false),
    });
  } else {
    const primaryFocal = minFocalLength(primaryRear);
    const separateUltrawide = listed.find(candidate => {
      if (candidate.cameraId === primaryRear.cameraId || primaryFocal == null) {
        return false;
      }
      const candidateFocal = minFocalLength(candidate);
      return candidateFocal != null && candidateFocal < primaryFocal;
    });
    if (separateUltrawide) {
      const subRange = separateUltrawide.manualSensor.zoomRatioRange ?? {
        min: 1.0,
        max: 1.0,
      };
      presets.push({
        id: 'ultrawide',
        label: '0.6×',
        targetCameraId: separateUltrawide.cameraId,
        zoomRatio: Math.min(subRange.max, Math.max(subRange.min, 1.0)),
        isDefault: false,
        isFixedFocus: isDeviceFixedFocus(separateUltrawide),
      });
    }
  }

  presets.push({
    id: 'wide',
    label: '1×',
    targetCameraId: primaryRear.cameraId,
    zoomRatio: Math.min(zoomRange.max, Math.max(zoomRange.min, 1.0)),
    isDefault: true,
    isFixedFocus: isDeviceFixedFocus(primaryRear),
  });

  if (zoomRange.max >= TELE_3X_ZOOM - 0.01) {
    presets.push({
      id: 'tele_3x',
      label: '3×',
      targetCameraId: primaryRear.cameraId,
      zoomRatio: Math.min(TELE_3X_ZOOM, zoomRange.max),
      isDefault: false,
      isFixedFocus: false,
    });
  }

  return presets;
}

/** Selects the active preset chip matching `activeCameraId` and `zoomRatio`, or `null` if custom. */
export function selectActivePresetId(
  presets: LensPresetOption[],
  activeCameraId: string | undefined,
  zoomRatio: number,
): string | null {
  if (presets.length === 0) {
    return null;
  }
  const matchingCamera = presets.filter(
    p => !p.targetCameraId || !activeCameraId || p.targetCameraId === activeCameraId,
  );
  const candidates = matchingCamera.length > 0 ? matchingCamera : presets;

  let best: LensPresetOption | null = null;
  let bestDelta = Number.POSITIVE_INFINITY;
  for (const preset of candidates) {
    const delta = Math.abs(preset.zoomRatio - zoomRatio);
    if (delta <= ZOOM_MATCH_EPSILON && delta < bestDelta) {
      best = preset;
      bestDelta = delta;
    }
  }
  return best?.id ?? null;
}

/**
 * Derives manual lens options across all rear and front cameras (`0.6×`, `1×`, `3×`, `Front`,
 * plus any additional listed lenses) for the Pro HUD lens selector.
 */
export function deriveManualLensOptions(
  matrix: CameraCapabilityMatrix | null,
): ManualLensOption[] {
  if (!matrix || matrix.cameras.length === 0) {
    return [
      {
        id: 'wide',
        label: '1×',
        subtitle: 'Wide',
        cameraId: '0',
        lensFacing: 'BACK',
        zoomRatio: 1.0,
        isFixedFocus: false,
      },
      {
        id: 'front',
        label: 'Front',
        subtitle: 'Selfie',
        cameraId: '1',
        lensFacing: 'FRONT',
        zoomRatio: 1.0,
        isFixedFocus: false,
      },
    ];
  }

  const options: ManualLensOption[] = [];
  const rearPresets = deriveLensPresets(matrix, 'BACK');
  const rearPrimary = selectPrimaryRear(
    matrix.cameras.filter(
      c => c.listedInCameraIdList && c.lensFacing.toUpperCase() === 'BACK',
    ),
  );

  for (const preset of rearPresets) {
    const camId = preset.targetCameraId ?? rearPrimary?.cameraId ?? '0';
    const device = matrix.cameras.find(c => c.cameraId === camId);
    const subtitle =
      preset.id === 'ultrawide'
        ? 'UW'
        : preset.id === 'tele_3x'
          ? 'Tele'
          : 'Wide';
    options.push({
      id: preset.id,
      label: preset.label,
      subtitle,
      cameraId: camId,
      lensFacing: 'BACK',
      zoomRatio: preset.zoomRatio,
      isFixedFocus: preset.isFixedFocus,
      focalLengthMm: device?.focalLengthsMm[0],
    });
  }

  const listedFront = matrix.cameras.filter(
    c => c.listedInCameraIdList && c.lensFacing.toUpperCase() === 'FRONT',
  );
  const primaryFront = selectPrimaryFront(listedFront);
  if (primaryFront) {
    const range = primaryFront.manualSensor.zoomRatioRange ?? { min: 1.0, max: 1.0 };
    options.push({
      id: 'front',
      label: 'Front',
      subtitle: 'Selfie',
      cameraId: primaryFront.cameraId,
      lensFacing: 'FRONT',
      zoomRatio: Math.min(range.max, Math.max(range.min, 1.0)),
      isFixedFocus: isDeviceFixedFocus(primaryFront),
      focalLengthMm: primaryFront.focalLengthsMm[0],
    });
  }

  for (const extraFront of listedFront) {
    if (primaryFront && extraFront.cameraId === primaryFront.cameraId) {
      continue;
    }
    const range = extraFront.manualSensor.zoomRatioRange ?? { min: 1.0, max: 1.0 };
    options.push({
      id: `front_${extraFront.cameraId}`,
      label: `Front ${extraFront.cameraId}`,
      subtitle: 'Wide Selfie',
      cameraId: extraFront.cameraId,
      lensFacing: 'FRONT',
      zoomRatio: Math.min(range.max, Math.max(range.min, 1.0)),
      isFixedFocus: isDeviceFixedFocus(extraFront),
      focalLengthMm: extraFront.focalLengthsMm[0],
    });
  }

  return options;
}

/** Selects the active manual lens option matching `activeCameraId`, `lensFacing`, and `zoomRatio`. */
export function selectActiveManualLensId(
  options: ManualLensOption[],
  activeCameraId: string | undefined,
  lensFacing: CameraLensFacing,
  zoomRatio: number,
): string | null {
  const candidates = options.filter(option => {
    if (activeCameraId) {
      return option.cameraId === activeCameraId && option.lensFacing === lensFacing;
    }
    return option.lensFacing === lensFacing;
  });
  const pool =
    candidates.length > 0
      ? candidates
      : options.filter(o => o.lensFacing === lensFacing);
  if (pool.length === 0) {
    return null;
  }
  let best: ManualLensOption | null = null;
  let bestDelta = Number.POSITIVE_INFINITY;
  for (const option of pool) {
    const delta = Math.abs(option.zoomRatio - zoomRatio);
    if (delta <= ZOOM_MATCH_EPSILON && delta < bestDelta) {
      best = option;
      bestDelta = delta;
    }
  }
  return best?.id ?? (lensFacing === 'FRONT' ? pool[0].id : null);
}

/** Resolves effective zoom/EV/flash/focus/Pro capabilities for the active camera + zoom. */
export function resolveActiveCameraCapabilities(
  matrix: CameraCapabilityMatrix | null,
  cameraId: string | undefined,
  lensFacing: CameraLensFacing,
  currentZoomRatio: number,
): ActiveCameraCapabilities {
  const device = findActiveCameraDevice(matrix, cameraId, lensFacing);
  if (!device) {
    return {
      cameraId: cameraId ?? 'unknown',
      lensFacing,
      zoomRange: { min: 1.0, max: 1.0 },
      evRange: { min: 0, max: 0 },
      evStep: 0,
      supportsExposureCompensation: false,
      hasFlashUnit: lensFacing === 'BACK',
      supportsAutoFocus: true,
      isFixedFocus: false,
      supportsManualSensor: false,
      supportsManualFocus: false,
      awbModes: ['AUTO'],
      supportsManualWhiteBalance: false,
      supportsAfLock: true,
      supportsAeLock: false,
      supportsRaw: false,
      supportsHeif: false,
      supportsBurstCapture: false,
      supportedStillFormats: ['JPEG'],
      supportsOpticalStabilization: false,
    };
  }

  const zoomRange = device.manualSensor.zoomRatioRange ?? { min: 1.0, max: 1.0 };
  const evRange = device.manualSensor.exposureCompensationRange ?? {
    min: 0,
    max: 0,
  };
  const evStep = device.manualSensor.exposureCompensationStep ?? 0;
  const supportsExposureCompensation = evRange.min < evRange.max && evStep > 0;
  const hasFlashUnit =
    Boolean(device.hasFlashUnit) ||
    device.manualSensor.aeModes.some(
      mode =>
        mode === 'ON_AUTO_FLASH' ||
        mode === 'ON_ALWAYS_FLASH' ||
        mode === 'ON_AUTO_FLASH_REDEYE',
    );

  let isFixedFocus = isDeviceFixedFocus(device);
  if (
    !isFixedFocus &&
    device.isLogicalMultiCamera &&
    currentZoomRatio < 1.0 - 0.01 &&
    matrix
  ) {
    const ultrawideSub = findUltrawideSubCamera(device, matrix.cameras);
    if (ultrawideSub) {
      isFixedFocus = isDeviceFixedFocus(ultrawideSub);
    }
  }

  const hasAfMode = device.manualSensor.afModes.some(m => m !== 'OFF');
  const isoRange = device.manualSensor.isoRange;
  const exposureTimeRangeNs = device.manualSensor.exposureTimeRangeNs;
  const supportsManualSensor =
    Boolean(device.supportsManualSensor) &&
    isoRange != null &&
    isoRange.min <= isoRange.max &&
    exposureTimeRangeNs != null &&
    exposureTimeRangeNs.min <= exposureTimeRangeNs.max;

  const minFocusDiopters = device.manualSensor.minimumFocusDistanceDiopters;
  const supportsManualFocus =
    !isFixedFocus && minFocusDiopters != null && minFocusDiopters > 0;

  const awbModes = device.manualSensor.awbModes
    .map(m => m.trim().toUpperCase())
    .filter((m): m is CameraWhiteBalanceMode =>
      (KNOWN_AWB_MODES as ReadonlyArray<string>).includes(m),
    );
  const normalizedAwbModes: CameraWhiteBalanceMode[] =
    awbModes.length > 0 ? awbModes : ['AUTO'];

  const supportsManualWhiteBalance = Boolean(
    device.manualSensor.supportsManualWhiteBalance ||
      device.manualSensor.supportsColorTemperature ||
      device.manualSensor.awbModes.includes('OFF'),
  );
  const supportsAfLock = !isFixedFocus && hasAfMode;
  const supportsAeLock =
    Boolean(device.manualSensor.aeLockAvailable) || supportsManualSensor;

  const rawFormats = device.supportedStillFormats ?? [];
  const supportsRaw =
    Boolean(device.supportsRaw) ||
    rawFormats.includes('RAW_SENSOR') ||
    rawFormats.includes('RAW');
  const supportsHeif =
    Boolean(device.supportsHeif) ||
    rawFormats.includes('HEIC') ||
    rawFormats.includes('HEIF');

  const supportedStillFormats: StillCaptureFormat[] = ['JPEG'];
  if (supportsRaw) {
    supportedStillFormats.push('RAW', 'JPEG_RAW');
  }
  if (supportsHeif) {
    supportedStillFormats.push('HEIF');
  }

  return {
    cameraId: device.cameraId,
    lensFacing,
    zoomRange,
    evRange,
    evStep,
    supportsExposureCompensation,
    hasFlashUnit,
    supportsAutoFocus: !isFixedFocus && hasAfMode,
    isFixedFocus,
    supportsManualSensor,
    isoRange,
    exposureTimeRangeNs,
    minimumFocusDistanceDiopters: minFocusDiopters,
    hyperfocalDistanceDiopters: device.manualSensor.hyperfocalDistanceDiopters,
    supportsManualFocus,
    awbModes: normalizedAwbModes,
    supportsManualWhiteBalance,
    colorTemperatureRange: device.manualSensor.colorTemperatureRange,
    supportsAfLock,
    supportsAeLock,
    supportsRaw,
    supportsHeif,
    supportsBurstCapture: Boolean(device.supportsBurstCapture),
    supportedStillFormats,
    supportsOpticalStabilization: Boolean(device.supportsOpticalStabilization),
    videoCapabilities: device.videoCapabilities,
  };
}

/** Finds the active [CameraDeviceCapability] for `cameraId` or primary camera for `lensFacing`. */
export function findActiveCameraDevice(
  matrix: CameraCapabilityMatrix | null,
  cameraId: string | undefined,
  lensFacing: CameraLensFacing,
): CameraDeviceCapability | undefined {
  if (!matrix || matrix.cameras.length === 0) {
    return undefined;
  }
  if (cameraId) {
    const exact = matrix.cameras.find(c => c.cameraId === cameraId);
    if (exact) {
      return exact;
    }
  }
  const listed = matrix.cameras.filter(
    c => c.listedInCameraIdList && c.lensFacing.toUpperCase() === lensFacing,
  );
  return lensFacing === 'FRONT'
    ? selectPrimaryFront(listed)
    : selectPrimaryRear(listed);
}

function selectPrimaryRear(
  listedRear: CameraDeviceCapability[],
): CameraDeviceCapability | undefined {
  if (listedRear.length === 0) {
    return undefined;
  }
  return [...listedRear].sort((a, b) => {
    if (a.isLogicalMultiCamera !== b.isLogicalMultiCamera) {
      return a.isLogicalMultiCamera ? -1 : 1;
    }
    if ((a.cameraId === '0') !== (b.cameraId === '0')) {
      return a.cameraId === '0' ? -1 : 1;
    }
    const spanA =
      (a.manualSensor.zoomRatioRange?.max ?? 1) -
      (a.manualSensor.zoomRatioRange?.min ?? 1);
    const spanB =
      (b.manualSensor.zoomRatioRange?.max ?? 1) -
      (b.manualSensor.zoomRatioRange?.min ?? 1);
    return spanB - spanA;
  })[0];
}

function selectPrimaryFront(
  listedFront: CameraDeviceCapability[],
): CameraDeviceCapability | undefined {
  if (listedFront.length === 0) {
    return undefined;
  }
  return [...listedFront].sort((a, b) => {
    const pixelsA =
      (a.pixelArraySize?.width ?? 0) * (a.pixelArraySize?.height ?? 0);
    const pixelsB =
      (b.pixelArraySize?.width ?? 0) * (b.pixelArraySize?.height ?? 0);
    if (pixelsA !== pixelsB) {
      return pixelsB - pixelsA;
    }
    return a.cameraId === '1' ? -1 : b.cameraId === '1' ? 1 : 0;
  })[0];
}

function findUltrawideSubCamera(
  logical: CameraDeviceCapability,
  allCameras: ReadonlyArray<CameraDeviceCapability>,
): CameraDeviceCapability | undefined {
  const subs = logical.physicalCameraIds
    .map(id => allCameras.find(c => c.cameraId === id))
    .filter((c): c is CameraDeviceCapability => c != null);
  if (subs.length === 0) {
    return undefined;
  }
  const logicalFocal = minFocalLength(logical);
  return subs
    .filter(sub => {
      const subFocal = minFocalLength(sub);
      if (logicalFocal != null && subFocal != null) {
        return subFocal < logicalFocal - 0.1;
      }
      return (sub.manualSensor.minimumFocusDistanceDiopters ?? 0) <= 0.001;
    })
    .sort((a, b) => (minFocalLength(a) ?? 999) - (minFocalLength(b) ?? 999))[0];
}

function isDeviceFixedFocus(device: CameraDeviceCapability): boolean {
  const minFocus = device.manualSensor.minimumFocusDistanceDiopters;
  const hasAfMode = device.manualSensor.afModes.some(m => m !== 'OFF');
  if (minFocus != null && minFocus <= 0) {
    return true;
  }
  if (minFocus == null && !hasAfMode) {
    return true;
  }
  return false;
}

function minFocalLength(device: CameraDeviceCapability): number | undefined {
  if (device.focalLengthsMm.length === 0) {
    return undefined;
  }
  return Math.min(...device.focalLengthsMm);
}
