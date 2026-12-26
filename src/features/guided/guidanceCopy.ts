import type {
  AutoCaptureState,
  DistanceCue,
  GuidanceUpdatedEvent,
  GuidedReference,
  GuidedReferenceAnalysisState,
  HorizontalCue,
  VerticalCue,
} from '../../native';

export type CueTone = 'idle' | 'adjust' | 'good';

export type GuidanceCueRow = {
  key: 'distance' | 'horizontal' | 'vertical';
  label: string;
  value: string;
  tone: CueTone;
};

export function formatMatchScorePercent(score: number): string {
  if (!Number.isFinite(score)) {
    return '0%';
  }
  return `${Math.round(Math.min(1, Math.max(0, score)) * 100)}%`;
}

export function formatConfidencePercent(confidence: number): string {
  if (!Number.isFinite(confidence)) {
    return '0%';
  }
  return `${Math.round(Math.min(1, Math.max(0, confidence)) * 100)}%`;
}

export function describeDistanceCue(cue: DistanceCue): GuidanceCueRow {
  switch (cue) {
    case 'MOVE_CLOSER':
      return { key: 'distance', label: 'Distance', value: 'Move closer', tone: 'adjust' };
    case 'MOVE_BACK':
      return { key: 'distance', label: 'Distance', value: 'Step back', tone: 'adjust' };
    case 'GOOD':
      return { key: 'distance', label: 'Distance', value: 'Distance good', tone: 'good' };
    default:
      return { key: 'distance', label: 'Distance', value: 'Finding subject…', tone: 'idle' };
  }
}

export function describeHorizontalCue(cue: HorizontalCue): GuidanceCueRow {
  switch (cue) {
    case 'MOVE_LEFT':
      return { key: 'horizontal', label: 'Position', value: 'Move left', tone: 'adjust' };
    case 'MOVE_RIGHT':
      return { key: 'horizontal', label: 'Position', value: 'Move right', tone: 'adjust' };
    case 'CENTERED':
      return { key: 'horizontal', label: 'Position', value: 'Centered', tone: 'good' };
    default:
      return { key: 'horizontal', label: 'Position', value: 'Align subject…', tone: 'idle' };
  }
}

export function describeVerticalCue(cue: VerticalCue): GuidanceCueRow {
  switch (cue) {
    case 'MOVE_UP':
      return { key: 'vertical', label: 'Framing', value: 'Move up', tone: 'adjust' };
    case 'MOVE_DOWN':
      return { key: 'vertical', label: 'Framing', value: 'Move down', tone: 'adjust' };
    case 'CENTERED':
      return { key: 'vertical', label: 'Framing', value: 'Height good', tone: 'good' };
    default:
      return { key: 'vertical', label: 'Framing', value: 'Frame subject…', tone: 'idle' };
  }
}

export function describeGuidanceCues(
  guidance: GuidanceUpdatedEvent | null,
): GuidanceCueRow[] {
  if (!guidance) {
    return [
      describeDistanceCue('UNKNOWN'),
      describeHorizontalCue('UNKNOWN'),
      describeVerticalCue('UNKNOWN'),
    ];
  }
  return [
    describeDistanceCue(guidance.distanceCue),
    describeHorizontalCue(guidance.horizontalCue),
    describeVerticalCue(guidance.verticalCue),
  ];
}

export function describePoseCorrection(
  guidance: GuidanceUpdatedEvent | null,
): string {
  if (!guidance) {
    return 'Waiting for live pose…';
  }
  const hint = guidance.poseCorrectionHint?.trim();
  if (hint) {
    return hint;
  }
  const hasActivePoseMatch =
    guidance.overallScore > 0 ||
    guidance.distanceCue !== 'UNKNOWN' ||
    guidance.horizontalCue !== 'UNKNOWN' ||
    guidance.verticalCue !== 'UNKNOWN';
  return hasActivePoseMatch
    ? 'Pose matches reference'
    : 'Align full torso in frame…';
}

export function describeAutoCaptureState(
  state: AutoCaptureState,
  autoCaptureEnabled: boolean,
): string {
  if (!autoCaptureEnabled || state === 'DISABLED') {
    return 'Auto-capture off';
  }
  switch (state) {
    case 'SEARCHING':
      return 'Searching for subject…';
    case 'ALIGNING':
      return 'Aligning pose…';
    case 'COUNTDOWN':
      return 'Hold still — capturing';
    case 'COOLDOWN':
      return 'Captured — stabilizing';
    default:
      return 'Auto-capture ready';
  }
}

export function isCountdownActive(
  guidance: GuidanceUpdatedEvent | null,
): boolean {
  if (!guidance) {
    return false;
  }
  return (
    guidance.autoCaptureState === 'COUNTDOWN' ||
    guidance.countdownSeconds != null
  );
}

export function describeReferenceAnalysisState(
  state: GuidedReferenceAnalysisState,
): { label: string; tone: 'default' | 'accent' | 'success' | 'danger' } {
  switch (state) {
    case 'READY':
      return { label: 'Pose Ready', tone: 'success' };
    case 'PENDING':
      return { label: 'Needs Analysis', tone: 'accent' };
    case 'UNSUPPORTED':
      return { label: 'Unsupported Image', tone: 'danger' };
    default:
      return { label: 'Analysis Failed', tone: 'danger' };
  }
}

export function describeReferenceReadiness(
  reference: GuidedReference | undefined,
): string {
  if (!reference) {
    return 'No reference selected';
  }
  if (reference.analysisState === 'READY') {
    const confidence = reference.signature?.confidence;
    return confidence != null
      ? `Pose ready • ${formatConfidencePercent(confidence)} confidence`
      : 'Pose ready';
  }
  return describeReferenceAnalysisState(reference.analysisState).label;
}

export function resolveOverlayImageUri(
  reference: GuidedReference | null | undefined,
  mode: 'FULL' | 'CUTOUT',
): { uri: string | undefined; isCutout: boolean; cutoutAvailable: boolean } {
  const cutoutUri = reference?.signature?.personMaskUri;
  const cutoutAvailable = Boolean(cutoutUri);
  if (mode === 'CUTOUT' && cutoutUri) {
    return { uri: cutoutUri, isCutout: true, cutoutAvailable };
  }
  return { uri: reference?.imageUri, isCutout: false, cutoutAvailable };
}
