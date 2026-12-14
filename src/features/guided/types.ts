import type { GuidedAttempt, GuidedReference } from '../../native';

export type PermissionStatus = 'checking' | 'granted' | 'denied' | 'blocked';

export type OverlayDisplayMode = 'FULL' | 'CUTOUT';

export type OverlayTransform = {
  opacity: number;
  scale: number;
  rotationDegrees: number;
  offsetX: number;
  offsetY: number;
};

export type OverlayTransformPatch = Partial<OverlayTransform>;

export type CompareViewMode = 'SPLIT' | 'SIDE_BY_SIDE';

export type CompareAttempt = GuidedAttempt;

export type GuidedReferenceSummary = GuidedReference;
