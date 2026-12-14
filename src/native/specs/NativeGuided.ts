import type { CodegenTypes, TurboModule } from 'react-native';
import { TurboModuleRegistry } from 'react-native';

export type GuidedRectPayload = {
  left: number;
  top: number;
  right: number;
  bottom: number;
};

export type GuidedReferenceSignatureSummaryPayload = {
  schemaVersion: number;
  confidence: number;
  landmarkCount: number;
  personMaskUri?: string;
  faceBounds?: GuidedRectPayload;
  bodyBounds?: GuidedRectPayload;
};

export type GuidedReferencePayload = {
  id: string;
  title: string;
  imageUri: string;
  thumbnailUri?: string;
  widthPx: number;
  heightPx: number;
  aspectRatio: number;
  sourceDisplayName?: string;
  sourceUri?: string;
  tags: ReadonlyArray<string>;
  analysisState: string;
  signature?: GuidedReferenceSignatureSummaryPayload;
  createdAtMs: number;
  updatedAtMs: number;
};

export type GuidedAttemptPayload = {
  attemptId: string;
  mediaUri: string;
  capturedAtMs: number;
  matchScore?: number;
  autoCaptured: boolean;
  lensFacing: string;
  referenceId?: string;
};

export type GuidedSessionPayload = {
  id: string;
  title: string;
  referenceIds: ReadonlyArray<string>;
  activeReferenceId?: string;
  attempts: ReadonlyArray<GuidedAttemptPayload>;
  status: string;
  startedAtMs: number;
  updatedAtMs: number;
  completedAtMs?: number;
};

export type ImportGuidedReferenceRequestPayload = {
  sourceUri: string;
  displayName?: string;
  title?: string;
  tags?: ReadonlyArray<string>;
};

export type UpdateGuidedReferenceRequestPayload = {
  referenceId: string;
  title?: string;
  tags?: ReadonlyArray<string>;
};

export type StartGuidedSessionRequestPayload = {
  sessionId?: string;
  referenceIds?: ReadonlyArray<string>;
  title?: string;
  activeReferenceId?: string;
  targetFps?: number;
};

export type StopGuidedSessionRequestPayload = {
  sessionId?: string;
  completeSession?: boolean;
};

export type SelectActiveReferenceRequestPayload = {
  sessionId: string;
  referenceId: string;
};

export type GuidedCaptureConfigPatchPayload = {
  autoCaptureEnabled?: boolean;
  captureThreshold?: number;
  captureExitThreshold?: number;
  stabilityHoldMs?: number;
  countdownMs?: number;
  cooldownMs?: number;
  minPoseConfidence?: number;
  smoothingAlpha?: number;
  cueHysteresisRatio?: number;
  horizontalTolerance?: number;
  verticalTolerance?: number;
  scaleTolerance?: number;
};

export type GuidedCaptureConfigPayload = {
  autoCaptureEnabled: boolean;
  captureThreshold: number;
  captureExitThreshold: number;
  stabilityHoldMs: number;
  countdownMs: number;
  cooldownMs: number;
  minPoseConfidence: number;
  smoothingAlpha: number;
  cueHysteresisRatio: number;
  horizontalTolerance: number;
  verticalTolerance: number;
  scaleTolerance: number;
};

export type GuidanceUpdatedEventPayload = {
  sessionId: string;
  referenceId: string;
  timestampMs: number;
  overallScore: number;
  confidence: number;
  distanceCue: string;
  horizontalCue: string;
  verticalCue: string;
  poseCorrectionHint?: string;
  countdownSeconds?: number;
  autoCaptureState: string;
};

export type GuidedCaptureCompletedEventPayload = {
  sessionId?: string;
  attemptId?: string;
  automatic: boolean;
  success: boolean;
  matchScore?: number;
  capturedAtMs?: number;
  mediaUri?: string;
  lensFacing?: string;
  errorMessage?: string;
  timestampMs: number;
};

export type GuidedSessionUpdatedEventPayload = {
  session: GuidedSessionPayload;
  reason: string;
  timestampMs: number;
};

export interface Spec extends TurboModule {
  listReferences(): Promise<ReadonlyArray<GuidedReferencePayload>>;
  importReference(
    request: ImportGuidedReferenceRequestPayload,
  ): Promise<GuidedReferencePayload>;
  updateReference(
    request: UpdateGuidedReferenceRequestPayload,
  ): Promise<GuidedReferencePayload>;
  deleteReference(referenceId: string): Promise<boolean>;
  prepareReferenceCutout(referenceId: string): Promise<GuidedReferencePayload>;
  startGuidedSession(
    request: StartGuidedSessionRequestPayload,
  ): Promise<GuidedSessionPayload>;
  stopGuidedSession(
    request: StopGuidedSessionRequestPayload,
  ): Promise<GuidedSessionPayload>;
  selectActiveReference(
    request: SelectActiveReferenceRequestPayload,
  ): Promise<GuidedSessionPayload>;
  configureGuidedCapture(
    patch: GuidedCaptureConfigPatchPayload,
  ): Promise<GuidedCaptureConfigPayload>;
  getGuidedCaptureConfig(): Promise<GuidedCaptureConfigPayload>;
  triggerManualGuidedCapture(): Promise<boolean>;
  getGuidedSessionAttempts(
    sessionId: string,
  ): Promise<ReadonlyArray<GuidedAttemptPayload>>;
  listSessions(): Promise<ReadonlyArray<GuidedSessionPayload>>;
  pickReferenceImage(): Promise<string>;

  readonly onGuidanceUpdated: CodegenTypes.EventEmitter<GuidanceUpdatedEventPayload>;
  readonly onGuidedCaptureCompleted: CodegenTypes.EventEmitter<GuidedCaptureCompletedEventPayload>;
  readonly onGuidedSessionUpdated: CodegenTypes.EventEmitter<GuidedSessionUpdatedEventPayload>;
}

export default TurboModuleRegistry.get<Spec>('NativeGuided');
