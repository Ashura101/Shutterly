import {
  type CameraCapabilityMatrix,
  type CameraDeviceCapability,
  type CameraLensFacing,
} from '../../native';
import type { ActiveCameraCapabilities, LensPresetOption } from './types';

const ULTRAWIDE_ZOOM = 0.6;
const TELE_3X_ZOOM = 3.0;
const ZOOM_MATCH_EPSILON = 0.08;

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

/** Resolves effective zoom/EV/flash/focus capabilities for the currently active camera + zoom. */
export function resolveActiveCameraCapabilities(
  matrix: CameraCapabilityMatrix | null,
  cameraId: string | undefined,
  lensFacing: CameraLensFacing,
  currentZoomRatio: number,
): ActiveCameraCapabilities {
  const device = findActiveDevice(matrix, cameraId, lensFacing);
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
    };
  }

  const zoomRange = device.manualSensor.zoomRatioRange ?? { min: 1.0, max: 1.0 };
  const evRange = device.manualSensor.exposureCompensationRange ?? {
    min: 0,
    max: 0,
  };
  const evStep = device.manualSensor.exposureCompensationStep ?? 0;
  const supportsExposureCompensation = evRange.min < evRange.max && evStep > 0;
  const hasFlashUnit = device.manualSensor.aeModes.some(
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
  };
}

function findActiveDevice(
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
