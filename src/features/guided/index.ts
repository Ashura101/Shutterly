export { GuidedScreen } from './GuidedScreen';
export {
  DEFAULT_OVERLAY_TRANSFORM,
  OVERLAY_OFFSET_LIMIT_PX,
  OVERLAY_OPACITY_MAX,
  OVERLAY_OPACITY_MIN,
  OVERLAY_ROTATION_MAX,
  OVERLAY_ROTATION_MIN,
  OVERLAY_SCALE_MAX,
  OVERLAY_SCALE_MIN,
  applyOverlayDrag,
  applyOverlayPinch,
  clampOverlayOffset,
  clampOverlayOpacity,
  clampOverlayRotation,
  clampOverlayScale,
  computeTouchAngleDegrees,
  computeTouchDistance,
  formatCompareSplitPercent,
  formatOverlayDegrees,
  formatOverlayOffset,
  formatOverlayPercent,
  formatOverlayScale,
  normalizeOverlayTransform,
  oppositeOverlayMode,
  resetOverlayTransform,
  rotateOverlayByQuarterTurn,
  updateOverlayTransform,
} from './guidedGeometry';
export {
  describeAutoCaptureState,
  describeDistanceCue,
  describeGuidanceCues,
  describeHorizontalCue,
  describePoseCorrection,
  describeReferenceAnalysisState,
  describeReferenceReadiness,
  describeVerticalCue,
  formatConfidencePercent,
  formatMatchScorePercent,
  isCountdownActive,
  resolveOverlayImageUri,
  type CueTone,
  type GuidanceCueRow,
} from './guidanceCopy';
export {
  LiveGuidanceHud,
  type LiveGuidanceHudProps,
} from './components/LiveGuidanceHud';
export {
  OverlayControlsPanel,
  type OverlayControlsPanelProps,
} from './components/OverlayControlsPanel';
export {
  ReferenceLibraryModal,
  type ReferenceLibraryModalProps,
} from './components/ReferenceLibraryModal';
export {
  ReferenceOverlay,
  type ReferenceOverlayProps,
} from './components/ReferenceOverlay';
export {
  SessionCompareModal,
  type SessionCompareModalProps,
} from './components/SessionCompareModal';
export {
  GuidedPermissionView,
  type GuidedPermissionViewProps,
} from './components/GuidedPermissionView';
export {
  GuidedTopBar,
  type GuidedTopBarProps,
} from './components/GuidedTopBar';
export {
  useGuidedController,
  type GuidedControllerActions,
  type GuidedControllerState,
} from './useGuidedController';
export {
  useGuidedOverlay,
  type GuidedOverlayController,
} from './useGuidedOverlay';
export type {
  CompareAttempt,
  CompareViewMode,
  OverlayDisplayMode,
  OverlayTransform,
  OverlayTransformPatch,
  PermissionStatus,
} from './types';
