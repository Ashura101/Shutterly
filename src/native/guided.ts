import type { EventSubscription } from 'react-native';
import NativeGuided, {
  type GuidedAttemptPayload,
  type GuidedCaptureCompletedEventPayload,
  type GuidedCaptureConfigPatchPayload,
  type GuidedCaptureConfigPayload,
  type GuidedRectPayload,
  type GuidedReferencePayload,
  type GuidedReferenceSignatureSummaryPayload,
  type GuidedSessionPayload,
  type GuidedSessionUpdatedEventPayload,
  type GuidanceUpdatedEventPayload,
  type ImportGuidedReferenceRequestPayload,
  type SelectActiveReferenceRequestPayload,
  type Spec as NativeGuidedSpec,
  type StartGuidedSessionRequestPayload,
  type StopGuidedSessionRequestPayload,
  type UpdateGuidedReferenceRequestPayload,
} from './specs/NativeGuided';
import { NativeBridgeUnavailableError } from './diagnostics';

export type GuidedReferenceAnalysisState =
  | 'PENDING'
  | 'READY'
  | 'UNSUPPORTED'
  | 'FAILED';
export type GuidedSessionStatus = 'ACTIVE' | 'COMPLETED' | 'ARCHIVED';
export type GuidedLensFacing = 'BACK' | 'FRONT';
export type AutoCaptureState =
  | 'DISABLED'
  | 'SEARCHING'
  | 'ALIGNING'
  | 'COUNTDOWN'
  | 'COOLDOWN';
export type DistanceCue = 'UNKNOWN' | 'MOVE_CLOSER' | 'MOVE_BACK' | 'GOOD';
export type HorizontalCue =
  | 'UNKNOWN'
  | 'MOVE_LEFT'
  | 'MOVE_RIGHT'
  | 'CENTERED';
export type VerticalCue = 'UNKNOWN' | 'MOVE_UP' | 'MOVE_DOWN' | 'CENTERED';

export type GuidedRect = GuidedRectPayload;

export type GuidedReferenceSignatureSummary = Omit<
  GuidedReferenceSignatureSummaryPayload,
  'schemaVersion' | 'confidence' | 'landmarkCount'
> & {
  schemaVersion: number;
  confidence: number;
  landmarkCount: number;
};

export type GuidedReference = Omit<
  GuidedReferencePayload,
  'analysisState' | 'signature'
> & {
  analysisState: GuidedReferenceAnalysisState;
  signature?: GuidedReferenceSignatureSummary;
};

export type GuidedAttempt = Omit<
  GuidedAttemptPayload,
  'lensFacing' | 'referenceId'
> & {
  lensFacing: GuidedLensFacing;
  referenceId?: string;
};

export type GuidedSession = Omit<
  GuidedSessionPayload,
  'attempts' | 'status'
> & {
  attempts: ReadonlyArray<GuidedAttempt>;
  status: GuidedSessionStatus;
};

export type ImportGuidedReferenceRequest = ImportGuidedReferenceRequestPayload;
export type UpdateGuidedReferenceRequest = UpdateGuidedReferenceRequestPayload;
export type StartGuidedSessionRequest = StartGuidedSessionRequestPayload;
export type StopGuidedSessionRequest = StopGuidedSessionRequestPayload;
export type SelectActiveReferenceRequest = SelectActiveReferenceRequestPayload;
export type GuidedCaptureConfigPatch = GuidedCaptureConfigPatchPayload;
export type GuidedCaptureConfig = GuidedCaptureConfigPayload;

export type GuidanceUpdatedEvent = Omit<
  GuidanceUpdatedEventPayload,
  'distanceCue' | 'horizontalCue' | 'verticalCue' | 'autoCaptureState'
> & {
  distanceCue: DistanceCue;
  horizontalCue: HorizontalCue;
  verticalCue: VerticalCue;
  autoCaptureState: AutoCaptureState;
};

export type GuidedCaptureCompletedEvent = GuidedCaptureCompletedEventPayload;

export type GuidedSessionUpdatedEvent = Omit<
  GuidedSessionUpdatedEventPayload,
  'session'
> & {
  session: GuidedSession;
};

const REFERENCE_ANALYSIS_STATES: ReadonlyArray<GuidedReferenceAnalysisState> = [
  'PENDING',
  'READY',
  'UNSUPPORTED',
  'FAILED',
];
const SESSION_STATUSES: ReadonlyArray<GuidedSessionStatus> = [
  'ACTIVE',
  'COMPLETED',
  'ARCHIVED',
];
const AUTO_CAPTURE_STATES: ReadonlyArray<AutoCaptureState> = [
  'DISABLED',
  'SEARCHING',
  'ALIGNING',
  'COUNTDOWN',
  'COOLDOWN',
];
const DISTANCE_CUES: ReadonlyArray<DistanceCue> = [
  'UNKNOWN',
  'MOVE_CLOSER',
  'MOVE_BACK',
  'GOOD',
];
const HORIZONTAL_CUES: ReadonlyArray<HorizontalCue> = [
  'UNKNOWN',
  'MOVE_LEFT',
  'MOVE_RIGHT',
  'CENTERED',
];
const VERTICAL_CUES: ReadonlyArray<VerticalCue> = [
  'UNKNOWN',
  'MOVE_UP',
  'MOVE_DOWN',
  'CENTERED',
];

function normalizeOptionalString(value: string | undefined): string | undefined {
  const trimmed = value?.trim();
  return trimmed && trimmed.length > 0 ? trimmed : undefined;
}

function normalizeNumber(value: number, fallback = 0): number {
  return Number.isFinite(value) ? value : fallback;
}

function normalizeCount(value: number): number {
  return Number.isFinite(value) ? Math.max(0, Math.trunc(value)) : 0;
}

function clampUnit(value: number): number {
  if (!Number.isFinite(value)) {
    return 0;
  }
  return Math.min(1, Math.max(0, value));
}

function normalizeEnum<T extends string>(
  value: string | undefined,
  allowed: ReadonlyArray<T>,
  fallback: T,
): T {
  const upper = value?.trim().toUpperCase();
  return allowed.includes(upper as T) ? (upper as T) : fallback;
}

function normalizeStringArray(values: ReadonlyArray<string> | undefined): string[] {
  if (!Array.isArray(values)) {
    return [];
  }
  return values
    .map(value => (typeof value === 'string' ? value.trim() : ''))
    .filter(value => value.length > 0);
}

function normalizeOptionalTags(
  values: ReadonlyArray<string> | undefined,
): string[] | undefined {
  return values === undefined ? undefined : normalizeStringArray(values);
}

function normalizeRect(
  payload: GuidedRectPayload | undefined,
): GuidedRect | undefined {
  if (!payload) {
    return undefined;
  }
  return {
    left: normalizeNumber(payload.left),
    top: normalizeNumber(payload.top),
    right: normalizeNumber(payload.right),
    bottom: normalizeNumber(payload.bottom),
  };
}

function normalizeReferenceSignature(
  payload: GuidedReferenceSignatureSummaryPayload,
): GuidedReferenceSignatureSummary {
  const personMaskUri = normalizeOptionalString(payload.personMaskUri);
  const faceBounds = normalizeRect(payload.faceBounds);
  const bodyBounds = normalizeRect(payload.bodyBounds);
  return {
    schemaVersion: normalizeCount(payload.schemaVersion),
    confidence: clampUnit(payload.confidence),
    landmarkCount: normalizeCount(payload.landmarkCount),
    ...(personMaskUri ? { personMaskUri } : {}),
    ...(faceBounds ? { faceBounds } : {}),
    ...(bodyBounds ? { bodyBounds } : {}),
  };
}

export function normalizeGuidedReference(
  payload: GuidedReferencePayload,
): GuidedReference {
  const widthPx = normalizeCount(payload.widthPx);
  const heightPx = normalizeCount(payload.heightPx);
  const storedAspectRatio = normalizeNumber(payload.aspectRatio, 0);
  const aspectRatio =
    storedAspectRatio > 0
      ? storedAspectRatio
      : heightPx > 0
        ? widthPx / heightPx
        : 1;
  const thumbnailUri = normalizeOptionalString(payload.thumbnailUri);
  const sourceDisplayName = normalizeOptionalString(payload.sourceDisplayName);
  const sourceUri = normalizeOptionalString(payload.sourceUri);
  const signature = payload.signature
    ? normalizeReferenceSignature(payload.signature)
    : undefined;
  return {
    id: payload.id?.trim() ?? '',
    title: payload.title?.trim() ?? '',
    imageUri: payload.imageUri?.trim() ?? '',
    ...(thumbnailUri ? { thumbnailUri } : {}),
    widthPx,
    heightPx,
    aspectRatio,
    ...(sourceDisplayName ? { sourceDisplayName } : {}),
    ...(sourceUri ? { sourceUri } : {}),
    tags: normalizeStringArray(payload.tags),
    analysisState: normalizeEnum(
      payload.analysisState,
      REFERENCE_ANALYSIS_STATES,
      'PENDING',
    ),
    ...(signature ? { signature } : {}),
    createdAtMs: normalizeNumber(payload.createdAtMs),
    updatedAtMs: normalizeNumber(payload.updatedAtMs),
  };
}

export function normalizeGuidedAttempt(
  payload: GuidedAttemptPayload,
): GuidedAttempt {
  const matchScore = payload.matchScore;
  const referenceId = normalizeOptionalString(payload.referenceId);
  return {
    attemptId: payload.attemptId?.trim() ?? '',
    mediaUri: payload.mediaUri?.trim() ?? '',
    capturedAtMs: normalizeNumber(payload.capturedAtMs),
    ...(matchScore != null && Number.isFinite(matchScore)
      ? { matchScore: clampUnit(matchScore) }
      : {}),
    autoCaptured: Boolean(payload.autoCaptured),
    lensFacing:
      payload.lensFacing?.trim().toUpperCase() === 'FRONT' ? 'FRONT' : 'BACK',
    ...(referenceId ? { referenceId } : {}),
  };
}

export function normalizeGuidedSession(
  payload: GuidedSessionPayload,
): GuidedSession {
  const activeReferenceId = normalizeOptionalString(payload.activeReferenceId);
  const completedAtMs = payload.completedAtMs;
  return {
    id: payload.id?.trim() ?? '',
    title: payload.title?.trim() ?? '',
    referenceIds: normalizeStringArray(payload.referenceIds),
    ...(activeReferenceId ? { activeReferenceId } : {}),
    attempts: Array.isArray(payload.attempts)
      ? payload.attempts.map(normalizeGuidedAttempt)
      : [],
    status: normalizeEnum(payload.status, SESSION_STATUSES, 'ACTIVE'),
    startedAtMs: normalizeNumber(payload.startedAtMs),
    updatedAtMs: normalizeNumber(payload.updatedAtMs),
    ...(completedAtMs != null && Number.isFinite(completedAtMs)
      ? { completedAtMs }
      : {}),
  };
}

export function normalizeGuidanceUpdatedEvent(
  payload: GuidanceUpdatedEventPayload,
): GuidanceUpdatedEvent {
  const poseCorrectionHint = normalizeOptionalString(payload.poseCorrectionHint);
  const countdownSeconds = payload.countdownSeconds;
  return {
    sessionId: payload.sessionId?.trim() ?? '',
    referenceId: payload.referenceId?.trim() ?? '',
    timestampMs: normalizeNumber(payload.timestampMs),
    overallScore: clampUnit(payload.overallScore),
    confidence: clampUnit(payload.confidence),
    distanceCue: normalizeEnum(
      payload.distanceCue,
      DISTANCE_CUES,
      'UNKNOWN',
    ),
    horizontalCue: normalizeEnum(
      payload.horizontalCue,
      HORIZONTAL_CUES,
      'UNKNOWN',
    ),
    verticalCue: normalizeEnum(payload.verticalCue, VERTICAL_CUES, 'UNKNOWN'),
    ...(poseCorrectionHint ? { poseCorrectionHint } : {}),
    ...(countdownSeconds != null && Number.isFinite(countdownSeconds)
      ? { countdownSeconds: Math.max(0, Math.trunc(countdownSeconds)) }
      : {}),
    autoCaptureState: normalizeEnum(
      payload.autoCaptureState,
      AUTO_CAPTURE_STATES,
      'DISABLED',
    ),
  };
}

export function normalizeGuidedCaptureCompletedEvent(
  payload: GuidedCaptureCompletedEventPayload,
): GuidedCaptureCompletedEvent {
  const sessionId = normalizeOptionalString(payload.sessionId);
  const attemptId = normalizeOptionalString(payload.attemptId);
  const matchScore = payload.matchScore;
  const capturedAtMs = payload.capturedAtMs;
  const mediaUri = normalizeOptionalString(payload.mediaUri);
  const lensFacing = normalizeOptionalString(payload.lensFacing);
  const errorMessage = normalizeOptionalString(payload.errorMessage);
  return {
    ...(sessionId ? { sessionId } : {}),
    ...(attemptId ? { attemptId } : {}),
    automatic: Boolean(payload.automatic),
    success: Boolean(payload.success),
    ...(matchScore != null && Number.isFinite(matchScore)
      ? { matchScore: clampUnit(matchScore) }
      : {}),
    ...(capturedAtMs != null && Number.isFinite(capturedAtMs)
      ? { capturedAtMs }
      : {}),
    ...(mediaUri ? { mediaUri } : {}),
    ...(lensFacing ? { lensFacing } : {}),
    ...(errorMessage ? { errorMessage } : {}),
    timestampMs: normalizeNumber(payload.timestampMs),
  };
}

export function normalizeGuidedSessionUpdatedEvent(
  payload: GuidedSessionUpdatedEventPayload,
): GuidedSessionUpdatedEvent {
  return {
    session: normalizeGuidedSession(payload.session),
    reason: normalizeOptionalString(payload.reason) ?? 'UNKNOWN',
    timestampMs: normalizeNumber(payload.timestampMs),
  };
}

export function normalizeGuidedCaptureConfig(
  payload: GuidedCaptureConfigPayload,
): GuidedCaptureConfig {
  const stabilityHoldMs = normalizeNumber(payload.stabilityHoldMs, 800);
  const countdownMs = normalizeNumber(payload.countdownMs, 1500);
  const cooldownMs = normalizeNumber(payload.cooldownMs, 3000);
  const horizontalTolerance = normalizeNumber(
    payload.horizontalTolerance,
    0.07,
  );
  const verticalTolerance = normalizeNumber(payload.verticalTolerance, 0.07);
  const scaleTolerance = normalizeNumber(payload.scaleTolerance, 0.18);
  return {
    autoCaptureEnabled: Boolean(payload.autoCaptureEnabled),
    captureThreshold: clampUnit(normalizeNumber(payload.captureThreshold, 0.78)),
    captureExitThreshold: clampUnit(
      normalizeNumber(payload.captureExitThreshold, 0.65),
    ),
    stabilityHoldMs: Math.max(0, Math.round(stabilityHoldMs)),
    countdownMs: Math.max(0, Math.round(countdownMs)),
    cooldownMs: Math.max(0, Math.round(cooldownMs)),
    minPoseConfidence: clampUnit(
      normalizeNumber(payload.minPoseConfidence, 0.45),
    ),
    smoothingAlpha: clampUnit(normalizeNumber(payload.smoothingAlpha, 0.35)),
    cueHysteresisRatio: clampUnit(
      normalizeNumber(payload.cueHysteresisRatio, 0.65),
    ),
    horizontalTolerance: horizontalTolerance > 0 ? horizontalTolerance : 0.07,
    verticalTolerance: verticalTolerance > 0 ? verticalTolerance : 0.07,
    scaleTolerance: scaleTolerance > 0 ? scaleTolerance : 0.18,
  };
}

export function isNativeGuidedAvailable(
  nativeModule: NativeGuidedSpec | null | undefined = NativeGuided,
): boolean {
  return nativeModule != null;
}

export async function listGuidedReferences(
  nativeModule: NativeGuidedSpec | null | undefined = NativeGuided,
): Promise<ReadonlyArray<GuidedReference>> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeGuided');
  }
  const list = await nativeModule.listReferences();
  return Array.isArray(list) ? list.map(normalizeGuidedReference) : [];
}

export async function importGuidedReference(
  request: ImportGuidedReferenceRequest,
  nativeModule: NativeGuidedSpec | null | undefined = NativeGuided,
): Promise<GuidedReference> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeGuided');
  }
  const displayName = normalizeOptionalString(request.displayName);
  const title = request.title?.trim();
  const payload = await nativeModule.importReference({
    sourceUri: request.sourceUri.trim(),
    ...(displayName ? { displayName } : {}),
    ...(title !== undefined ? { title } : {}),
    ...(request.tags !== undefined
      ? { tags: normalizeStringArray(request.tags) }
      : {}),
  });
  return normalizeGuidedReference(payload);
}

export async function updateGuidedReference(
  request: UpdateGuidedReferenceRequest,
  nativeModule: NativeGuidedSpec | null | undefined = NativeGuided,
): Promise<GuidedReference> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeGuided');
  }
  const tags = normalizeOptionalTags(request.tags);
  const payload = await nativeModule.updateReference({
    referenceId: request.referenceId.trim(),
    ...(request.title !== undefined ? { title: request.title.trim() } : {}),
    ...(tags !== undefined ? { tags } : {}),
  });
  return normalizeGuidedReference(payload);
}

export async function deleteGuidedReference(
  referenceId: string,
  nativeModule: NativeGuidedSpec | null | undefined = NativeGuided,
): Promise<boolean> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeGuided');
  }
  return Boolean(await nativeModule.deleteReference(referenceId.trim()));
}

export async function prepareGuidedReferenceCutout(
  referenceId: string,
  nativeModule: NativeGuidedSpec | null | undefined = NativeGuided,
): Promise<GuidedReference> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeGuided');
  }
  const payload = await nativeModule.prepareReferenceCutout(
    referenceId.trim(),
  );
  return normalizeGuidedReference(payload);
}

export async function startGuidedSession(
  request: StartGuidedSessionRequest = {},
  nativeModule: NativeGuidedSpec | null | undefined = NativeGuided,
): Promise<GuidedSession> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeGuided');
  }
  const sessionId = normalizeOptionalString(request.sessionId);
  const title = normalizeOptionalString(request.title);
  const activeReferenceId = normalizeOptionalString(request.activeReferenceId);
  const targetFps =
    request.targetFps != null && Number.isFinite(request.targetFps)
      ? Math.round(request.targetFps)
      : undefined;
  const payload = await nativeModule.startGuidedSession({
    ...(sessionId ? { sessionId } : {}),
    ...(request.referenceIds !== undefined
      ? { referenceIds: normalizeStringArray(request.referenceIds) }
      : {}),
    ...(title ? { title } : {}),
    ...(activeReferenceId ? { activeReferenceId } : {}),
    ...(targetFps !== undefined ? { targetFps } : {}),
  });
  return normalizeGuidedSession(payload);
}

export async function stopGuidedSession(
  request: StopGuidedSessionRequest = {},
  nativeModule: NativeGuidedSpec | null | undefined = NativeGuided,
): Promise<GuidedSession> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeGuided');
  }
  const sessionId = normalizeOptionalString(request.sessionId);
  const payload = await nativeModule.stopGuidedSession({
    ...(sessionId ? { sessionId } : {}),
    ...(request.completeSession !== undefined
      ? { completeSession: Boolean(request.completeSession) }
      : {}),
  });
  return normalizeGuidedSession(payload);
}

export async function selectActiveGuidedReference(
  request: SelectActiveReferenceRequest,
  nativeModule: NativeGuidedSpec | null | undefined = NativeGuided,
): Promise<GuidedSession> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeGuided');
  }
  const payload = await nativeModule.selectActiveReference({
    sessionId: request.sessionId.trim(),
    referenceId: request.referenceId.trim(),
  });
  return normalizeGuidedSession(payload);
}

export async function configureGuidedCapture(
  patch: GuidedCaptureConfigPatch,
  nativeModule: NativeGuidedSpec | null | undefined = NativeGuided,
): Promise<GuidedCaptureConfig> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeGuided');
  }
  const payloadPatch: GuidedCaptureConfigPatchPayload = {
    ...(patch.autoCaptureEnabled !== undefined
      ? { autoCaptureEnabled: Boolean(patch.autoCaptureEnabled) }
      : {}),
    ...(isFiniteNumber(patch.captureThreshold)
      ? { captureThreshold: patch.captureThreshold }
      : {}),
    ...(isFiniteNumber(patch.captureExitThreshold)
      ? { captureExitThreshold: patch.captureExitThreshold }
      : {}),
    ...(isFiniteNumber(patch.stabilityHoldMs)
      ? { stabilityHoldMs: patch.stabilityHoldMs }
      : {}),
    ...(isFiniteNumber(patch.countdownMs)
      ? { countdownMs: patch.countdownMs }
      : {}),
    ...(isFiniteNumber(patch.cooldownMs)
      ? { cooldownMs: patch.cooldownMs }
      : {}),
    ...(isFiniteNumber(patch.minPoseConfidence)
      ? { minPoseConfidence: patch.minPoseConfidence }
      : {}),
    ...(isFiniteNumber(patch.smoothingAlpha)
      ? { smoothingAlpha: patch.smoothingAlpha }
      : {}),
    ...(isFiniteNumber(patch.cueHysteresisRatio)
      ? { cueHysteresisRatio: patch.cueHysteresisRatio }
      : {}),
    ...(isFiniteNumber(patch.horizontalTolerance)
      ? { horizontalTolerance: patch.horizontalTolerance }
      : {}),
    ...(isFiniteNumber(patch.verticalTolerance)
      ? { verticalTolerance: patch.verticalTolerance }
      : {}),
    ...(isFiniteNumber(patch.scaleTolerance)
      ? { scaleTolerance: patch.scaleTolerance }
      : {}),
  };
  const payload = await nativeModule.configureGuidedCapture(payloadPatch);
  return normalizeGuidedCaptureConfig(payload);
}

export async function getGuidedCaptureConfig(
  nativeModule: NativeGuidedSpec | null | undefined = NativeGuided,
): Promise<GuidedCaptureConfig> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeGuided');
  }
  const payload = await nativeModule.getGuidedCaptureConfig();
  return normalizeGuidedCaptureConfig(payload);
}

export async function triggerManualGuidedCapture(
  nativeModule: NativeGuidedSpec | null | undefined = NativeGuided,
): Promise<boolean> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeGuided');
  }
  return Boolean(await nativeModule.triggerManualGuidedCapture());
}

export async function getGuidedSessionAttempts(
  sessionId: string,
  nativeModule: NativeGuidedSpec | null | undefined = NativeGuided,
): Promise<ReadonlyArray<GuidedAttempt>> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeGuided');
  }
  const attempts = await nativeModule.getGuidedSessionAttempts(
    sessionId.trim(),
  );
  return Array.isArray(attempts) ? attempts.map(normalizeGuidedAttempt) : [];
}

export async function listGuidedSessions(
  nativeModule: NativeGuidedSpec | null | undefined = NativeGuided,
): Promise<ReadonlyArray<GuidedSession>> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeGuided');
  }
  const list = await nativeModule.listSessions();
  return Array.isArray(list) ? list.map(normalizeGuidedSession) : [];
}

export async function pickGuidedReferenceImage(
  nativeModule: NativeGuidedSpec | null | undefined = NativeGuided,
): Promise<string | undefined> {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeGuided');
  }
  const uri = await nativeModule.pickReferenceImage();
  const normalized = normalizeOptionalString(typeof uri === 'string' ? uri : undefined);
  return normalized;
}

export function addGuidanceUpdatedListener(
  listener: (event: GuidanceUpdatedEvent) => void,
  nativeModule: NativeGuidedSpec | null | undefined = NativeGuided,
): EventSubscription {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeGuided');
  }
  return nativeModule.onGuidanceUpdated(payload => {
    listener(normalizeGuidanceUpdatedEvent(payload));
  });
}

export function addGuidedCaptureCompletedListener(
  listener: (event: GuidedCaptureCompletedEvent) => void,
  nativeModule: NativeGuidedSpec | null | undefined = NativeGuided,
): EventSubscription {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeGuided');
  }
  return nativeModule.onGuidedCaptureCompleted(payload => {
    listener(normalizeGuidedCaptureCompletedEvent(payload));
  });
}

export function addGuidedSessionUpdatedListener(
  listener: (event: GuidedSessionUpdatedEvent) => void,
  nativeModule: NativeGuidedSpec | null | undefined = NativeGuided,
): EventSubscription {
  if (!nativeModule) {
    throw new NativeBridgeUnavailableError('NativeGuided');
  }
  return nativeModule.onGuidedSessionUpdated(payload => {
    listener(normalizeGuidedSessionUpdatedEvent(payload));
  });
}

function isFiniteNumber(value: number | undefined): value is number {
  return value != null && Number.isFinite(value);
}
