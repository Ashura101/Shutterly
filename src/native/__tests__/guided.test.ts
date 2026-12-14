import {
  addGuidedCaptureCompletedListener,
  addGuidanceUpdatedListener,
  addGuidedSessionUpdatedListener,
  configureGuidedCapture,
  deleteGuidedReference,
  getGuidedCaptureConfig,
  getGuidedSessionAttempts,
  importGuidedReference,
  isNativeGuidedAvailable,
  listGuidedReferences,
  listGuidedSessions,
  normalizeGuidedAttempt,
  normalizeGuidedCaptureCompletedEvent,
  normalizeGuidedCaptureConfig,
  normalizeGuidedReference,
  normalizeGuidedSession,
  normalizeGuidedSessionUpdatedEvent,
  normalizeGuidanceUpdatedEvent,
  pickGuidedReferenceImage,
  prepareGuidedReferenceCutout,
  selectActiveGuidedReference,
  startGuidedSession,
  stopGuidedSession,
  triggerManualGuidedCapture,
  updateGuidedReference,
} from '../guided';
import { NativeBridgeUnavailableError } from '../diagnostics';
import type {
  GuidanceUpdatedEventPayload,
  GuidedCaptureCompletedEventPayload,
  GuidedCaptureConfigPayload,
  GuidedReferencePayload,
  GuidedSessionPayload,
  GuidedSessionUpdatedEventPayload,
  Spec as NativeGuidedSpec,
} from '../specs/NativeGuided';

function sampleReferencePayload(): GuidedReferencePayload {
  return {
    id: ' ref_1 ',
    title: ' Studio Light ',
    imageUri: ' file:///managed/ref_1/source.jpg ',
    thumbnailUri: ' file:///managed/ref_1/thumb.jpg ',
    widthPx: 4032.8,
    heightPx: 3024,
    aspectRatio: 4 / 3,
    sourceDisplayName: ' IMG_0001.jpg ',
    sourceUri: ' content://media/external/images/42 ',
    tags: [' Portrait ', '', '  '],
    analysisState: ' ready ',
    signature: {
      schemaVersion: 1,
      confidence: 0.92,
      landmarkCount: 33,
      personMaskUri: ' file:///managed/ref_1/person_mask.png ',
      faceBounds: { left: 0.4, top: 0.1, right: 0.6, bottom: 0.3 },
    },
    createdAtMs: 1000,
    updatedAtMs: 2000,
  };
}

function sampleSessionPayload(): GuidedSessionPayload {
  return {
    id: ' session_1 ',
    title: ' Golden hour ',
    referenceIds: [' ref_1 ', '', 'ref_2'],
    activeReferenceId: ' ref_1 ',
    attempts: [
      {
        attemptId: ' attempt_1 ',
        mediaUri: ' content://media/external/images/media/9 ',
        capturedAtMs: 5000,
        matchScore: 0.88,
        autoCaptured: true,
        lensFacing: 'front',
      },
    ],
    status: 'completed',
    startedAtMs: 1000,
    updatedAtMs: 6000,
    completedAtMs: 6000,
  };
}

function sampleConfigPayload(): GuidedCaptureConfigPayload {
  return {
    autoCaptureEnabled: true,
    captureThreshold: 0.8,
    captureExitThreshold: 0.66,
    stabilityHoldMs: 900,
    countdownMs: 1600,
    cooldownMs: 3200,
    minPoseConfidence: 0.5,
    smoothingAlpha: 0.4,
    cueHysteresisRatio: 0.7,
    horizontalTolerance: 0.08,
    verticalTolerance: 0.09,
    scaleTolerance: 0.2,
  };
}

function createFakeSpec(overrides: Partial<NativeGuidedSpec> = {}): NativeGuidedSpec {
  return {
    listReferences: jest.fn().mockResolvedValue([sampleReferencePayload()]),
    importReference: jest.fn().mockResolvedValue(sampleReferencePayload()),
    updateReference: jest.fn().mockResolvedValue(sampleReferencePayload()),
    deleteReference: jest.fn().mockResolvedValue(true),
    prepareReferenceCutout: jest.fn().mockResolvedValue({
      ...sampleReferencePayload(),
      analysisState: 'READY',
    }),
    startGuidedSession: jest.fn().mockResolvedValue(sampleSessionPayload()),
    stopGuidedSession: jest.fn().mockResolvedValue(sampleSessionPayload()),
    selectActiveReference: jest.fn().mockResolvedValue(sampleSessionPayload()),
    configureGuidedCapture: jest.fn().mockResolvedValue(sampleConfigPayload()),
    getGuidedCaptureConfig: jest.fn().mockResolvedValue(sampleConfigPayload()),
    triggerManualGuidedCapture: jest.fn().mockResolvedValue(true),
    getGuidedSessionAttempts: jest
      .fn()
      .mockResolvedValue(sampleSessionPayload().attempts),
    listSessions: jest.fn().mockResolvedValue([sampleSessionPayload()]),
    pickReferenceImage: jest.fn().mockResolvedValue('content://picker/1'),
    onGuidanceUpdated: jest.fn().mockReturnValue({ remove: jest.fn() }),
    onGuidedCaptureCompleted: jest.fn().mockReturnValue({ remove: jest.fn() }),
    onGuidedSessionUpdated: jest.fn().mockReturnValue({ remove: jest.fn() }),
    ...overrides,
  };
}

describe('NativeGuided TS wrapper', () => {
  it('normalizes reference, attempt, and session payloads', () => {
    const reference = normalizeGuidedReference(sampleReferencePayload());
    expect(reference).toEqual({
      id: 'ref_1',
      title: 'Studio Light',
      imageUri: 'file:///managed/ref_1/source.jpg',
      thumbnailUri: 'file:///managed/ref_1/thumb.jpg',
      widthPx: 4032,
      heightPx: 3024,
      aspectRatio: 4 / 3,
      sourceDisplayName: 'IMG_0001.jpg',
      sourceUri: 'content://media/external/images/42',
      tags: ['Portrait'],
      analysisState: 'READY',
      signature: {
        schemaVersion: 1,
        confidence: 0.92,
        landmarkCount: 33,
        personMaskUri: 'file:///managed/ref_1/person_mask.png',
        faceBounds: { left: 0.4, top: 0.1, right: 0.6, bottom: 0.3 },
      },
      createdAtMs: 1000,
      updatedAtMs: 2000,
    });

    expect(
      normalizeGuidedReference({
        ...sampleReferencePayload(),
        id: 'ref_fallback',
        thumbnailUri: '  ',
        analysisState: 'mystery',
        signature: undefined,
        aspectRatio: 0,
        widthPx: 300,
        heightPx: 600,
      }),
    ).toMatchObject({
      id: 'ref_fallback',
      analysisState: 'PENDING',
      aspectRatio: 0.5,
    });

    expect(
      normalizeGuidedAttempt({
        attemptId: ' a ',
        mediaUri: ' content://x ',
        capturedAtMs: 10,
        matchScore: 1.4,
        autoCaptured: false,
        lensFacing: 'BACK',
      }),
    ).toEqual({
      attemptId: 'a',
      mediaUri: 'content://x',
      capturedAtMs: 10,
      matchScore: 1,
      autoCaptured: false,
      lensFacing: 'BACK',
    });

    const session = normalizeGuidedSession(sampleSessionPayload());
    expect(session.id).toBe('session_1');
    expect(session.referenceIds).toEqual(['ref_1', 'ref_2']);
    expect(session.activeReferenceId).toBe('ref_1');
    expect(session.status).toBe('COMPLETED');
    expect(session.completedAtMs).toBe(6000);
    expect(session.attempts[0]).toMatchObject({
      attemptId: 'attempt_1',
      lensFacing: 'FRONT',
      autoCaptured: true,
    });
    expect(
      normalizeGuidedSession({ ...sampleSessionPayload(), status: 'odd' }).status,
    ).toBe('ACTIVE');
  });

  it('normalizes throttle/guidance/capture/session event payloads and config', () => {
    const guidancePayload: GuidanceUpdatedEventPayload = {
      sessionId: ' s ',
      referenceId: ' r ',
      timestampMs: 120,
      overallScore: 0.91,
      confidence: 0.77,
      distanceCue: 'move_closer',
      horizontalCue: 'MOVE_LEFT',
      verticalCue: 'bad',
      poseCorrectionHint: ' Raise your left arm ',
      countdownSeconds: 2.4,
      autoCaptureState: 'countdown',
    };
    expect(normalizeGuidanceUpdatedEvent(guidancePayload)).toEqual({
      sessionId: 's',
      referenceId: 'r',
      timestampMs: 120,
      overallScore: 0.91,
      confidence: 0.77,
      distanceCue: 'MOVE_CLOSER',
      horizontalCue: 'MOVE_LEFT',
      verticalCue: 'UNKNOWN',
      poseCorrectionHint: 'Raise your left arm',
      countdownSeconds: 2,
      autoCaptureState: 'COUNTDOWN',
    });

    const capturePayload: GuidedCaptureCompletedEventPayload = {
      sessionId: ' s ',
      attemptId: ' a ',
      automatic: true,
      success: true,
      matchScore: 0.87,
      capturedAtMs: 9000,
      mediaUri: ' content://media/9 ',
      lensFacing: 'BACK',
      timestampMs: 9001,
    };
    expect(normalizeGuidedCaptureCompletedEvent(capturePayload)).toEqual({
      sessionId: 's',
      attemptId: 'a',
      automatic: true,
      success: true,
      matchScore: 0.87,
      capturedAtMs: 9000,
      mediaUri: 'content://media/9',
      lensFacing: 'BACK',
      timestampMs: 9001,
    });

    const sessionUpdatedPayload: GuidedSessionUpdatedEventPayload = {
      session: sampleSessionPayload(),
      reason: ' attempt_recorded ',
      timestampMs: 9500,
    };
    const updated = normalizeGuidedSessionUpdatedEvent(sessionUpdatedPayload);
    expect(updated.reason).toBe('attempt_recorded');
    expect(updated.session.id).toBe('session_1');
    expect(updated.timestampMs).toBe(9500);

    expect(normalizeGuidedCaptureConfig(sampleConfigPayload())).toEqual({
      autoCaptureEnabled: true,
      captureThreshold: 0.8,
      captureExitThreshold: 0.66,
      stabilityHoldMs: 900,
      countdownMs: 1600,
      cooldownMs: 3200,
      minPoseConfidence: 0.5,
      smoothingAlpha: 0.4,
      cueHysteresisRatio: 0.7,
      horizontalTolerance: 0.08,
      verticalTolerance: 0.09,
      scaleTolerance: 0.2,
    });
    expect(
      normalizeGuidedCaptureConfig({
        ...sampleConfigPayload(),
        captureThreshold: 5,
        stabilityHoldMs: -10,
        horizontalTolerance: 0,
      }),
    ).toMatchObject({
      captureThreshold: 1,
      stabilityHoldMs: 0,
      horizontalTolerance: 0.07,
    });
  });

  it('delegates reference CRUD, preparation, session lifecycle, and capture calls', async () => {
    const spec = createFakeSpec();

    const references = await listGuidedReferences(spec);
    expect(spec.listReferences).toHaveBeenCalledTimes(1);
    expect(references[0].id).toBe('ref_1');

    await importGuidedReference(
      {
        sourceUri: ' content://picker/1 ',
        displayName: ' IMG_1.jpg ',
        title: ' Night ',
        tags: [' city ', ''],
      },
      spec,
    );
    expect(spec.importReference).toHaveBeenCalledWith({
      sourceUri: 'content://picker/1',
      displayName: 'IMG_1.jpg',
      title: 'Night',
      tags: ['city'],
    });

    await updateGuidedReference(
      { referenceId: ' ref_1 ', title: ' Renamed ', tags: [' a ', ' '] },
      spec,
    );
    expect(spec.updateReference).toHaveBeenCalledWith({
      referenceId: 'ref_1',
      title: 'Renamed',
      tags: ['a'],
    });

    expect(await deleteGuidedReference(' ref_1 ', spec)).toBe(true);
    expect(spec.deleteReference).toHaveBeenCalledWith('ref_1');

    await prepareGuidedReferenceCutout(' ref_1 ', spec);
    expect(spec.prepareReferenceCutout).toHaveBeenCalledWith('ref_1');

    await startGuidedSession(
      {
        referenceIds: [' ref_1 ', '', 'ref_2'],
        title: ' Session ',
        activeReferenceId: ' ref_1 ',
        targetFps: 20.4,
      },
      spec,
    );
    expect(spec.startGuidedSession).toHaveBeenCalledWith({
      referenceIds: ['ref_1', 'ref_2'],
      title: 'Session',
      activeReferenceId: 'ref_1',
      targetFps: 20,
    });

    await stopGuidedSession({ sessionId: ' session_1 ', completeSession: true }, spec);
    expect(spec.stopGuidedSession).toHaveBeenCalledWith({
      sessionId: 'session_1',
      completeSession: true,
    });

    await selectActiveGuidedReference(
      { sessionId: ' session_1 ', referenceId: ' ref_2 ' },
      spec,
    );
    expect(spec.selectActiveReference).toHaveBeenCalledWith({
      sessionId: 'session_1',
      referenceId: 'ref_2',
    });

    await configureGuidedCapture(
      {
        autoCaptureEnabled: false,
        captureThreshold: 0.82,
        stabilityHoldMs: Number.NaN,
        smoothingAlpha: 0.5,
      },
      spec,
    );
    expect(spec.configureGuidedCapture).toHaveBeenCalledWith({
      autoCaptureEnabled: false,
      captureThreshold: 0.82,
      smoothingAlpha: 0.5,
    });

    const config = await getGuidedCaptureConfig(spec);
    expect(config.autoCaptureEnabled).toBe(true);
    expect(await triggerManualGuidedCapture(spec)).toBe(true);

    const attempts = await getGuidedSessionAttempts(' session_1 ', spec);
    expect(spec.getGuidedSessionAttempts).toHaveBeenCalledWith('session_1');
    expect(attempts[0].attemptId).toBe('attempt_1');
  });

  it('subscribes to normalized events and returns native subscriptions', () => {
    let guidanceHandler:
      | ((payload: GuidanceUpdatedEventPayload) => void)
      | undefined;
    let captureHandler:
      | ((payload: GuidedCaptureCompletedEventPayload) => void)
      | undefined;
    let sessionHandler:
      | ((payload: GuidedSessionUpdatedEventPayload) => void)
      | undefined;
    const remove = jest.fn();
    const spec = createFakeSpec({
      onGuidanceUpdated: jest.fn(handler => {
        guidanceHandler = handler;
        return { remove };
      }),
      onGuidedCaptureCompleted: jest.fn(handler => {
        captureHandler = handler;
        return { remove };
      }),
      onGuidedSessionUpdated: jest.fn(handler => {
        sessionHandler = handler;
        return { remove };
      }),
    });

    const guidanceEvents: unknown[] = [];
    const guidanceSub = addGuidanceUpdatedListener(
      event => guidanceEvents.push(event),
      spec,
    );
    const captureEvents: unknown[] = [];
    const captureSub = addGuidedCaptureCompletedListener(
      event => captureEvents.push(event),
      spec,
    );
    const sessionEvents: unknown[] = [];
    const sessionSub = addGuidedSessionUpdatedListener(
      event => sessionEvents.push(event),
      spec,
    );

    guidanceHandler?.({
      sessionId: 's',
      referenceId: 'r',
      timestampMs: 1,
      overallScore: 0.5,
      confidence: 0.6,
      distanceCue: 'GOOD',
      horizontalCue: 'CENTERED',
      verticalCue: 'CENTERED',
      countdownSeconds: 3,
      autoCaptureState: 'COUNTDOWN',
    });
    captureHandler?.({
      sessionId: 's',
      automatic: false,
      success: false,
      errorMessage: ' shutter busy ',
      timestampMs: 2,
    });
    sessionHandler?.({
      session: sampleSessionPayload(),
      reason: 'SESSION_STARTED',
      timestampMs: 3,
    });

    expect(guidanceEvents[0]).toMatchObject({
      sessionId: 's',
      distanceCue: 'GOOD',
      autoCaptureState: 'COUNTDOWN',
    });
    expect(captureEvents[0]).toMatchObject({
      automatic: false,
      success: false,
      errorMessage: 'shutter busy',
    });
    expect(sessionEvents[0]).toMatchObject({
      reason: 'SESSION_STARTED',
      session: { id: 'session_1' },
    });
    expect(guidanceSub.remove).toBe(remove);
    expect(captureSub.remove).toBe(remove);
    expect(sessionSub.remove).toBe(remove);
  });

  it('lists normalized guided sessions and preserves attempt reference ids', async () => {
    const nativeModule = createFakeSpec();
    const sessions = await listGuidedSessions(nativeModule);
    expect(sessions).toHaveLength(1);
    expect(sessions[0]).toMatchObject({
      id: 'session_1',
      status: 'COMPLETED',
      activeReferenceId: 'ref_1',
    });
    expect(normalizeGuidedAttempt({
      attemptId: ' a ',
      mediaUri: ' content://x ',
      capturedAtMs: 10,
      matchScore: 0.5,
      autoCaptured: false,
      lensFacing: 'FRONT',
      referenceId: ' ref_2 ',
    })).toMatchObject({ referenceId: 'ref_2', lensFacing: 'FRONT' });
  });

  it('delegates image picker requests and normalizes cancelled/blank URIs', async () => {
    const nativeModule = createFakeSpec();
    await expect(
      pickGuidedReferenceImage(nativeModule),
    ).resolves.toBe('content://picker/1');
    expect(nativeModule.pickReferenceImage).toHaveBeenCalledTimes(1);

    jest.mocked(nativeModule.pickReferenceImage).mockResolvedValueOnce('   ');
    await expect(
      pickGuidedReferenceImage(nativeModule),
    ).resolves.toBeUndefined();
  });

  it('throws NativeBridgeUnavailableError when NativeGuided is unavailable', async () => {
    expect(isNativeGuidedAvailable(null)).toBe(false);
    expect(isNativeGuidedAvailable(createFakeSpec())).toBe(true);

    const calls: Array<() => Promise<unknown>> = [
      () => listGuidedReferences(null),
      () => importGuidedReference({ sourceUri: 'content://x' }, null),
      () => updateGuidedReference({ referenceId: 'ref_1', title: 'X' }, null),
      () => deleteGuidedReference('ref_1', null),
      () => prepareGuidedReferenceCutout('ref_1', null),
      () => startGuidedSession({ referenceIds: ['ref_1'] }, null),
      () => stopGuidedSession({}, null),
      () =>
        selectActiveGuidedReference(
          { sessionId: 'session_1', referenceId: 'ref_1' },
          null,
        ),
      () => configureGuidedCapture({ smoothingAlpha: 0.4 }, null),
      () => getGuidedCaptureConfig(null),
      () => triggerManualGuidedCapture(null),
      () => getGuidedSessionAttempts('session_1', null),
      () => listGuidedSessions(null),
      () => pickGuidedReferenceImage(null),
    ];
    for (const call of calls) {
      await expect(call()).rejects.toThrow(NativeBridgeUnavailableError);
    }

    expect(() => addGuidanceUpdatedListener(() => {}, null)).toThrow(
      NativeBridgeUnavailableError,
    );
    expect(() => addGuidedCaptureCompletedListener(() => {}, null)).toThrow(
      NativeBridgeUnavailableError,
    );
    expect(() => addGuidedSessionUpdatedListener(() => {}, null)).toThrow(
      NativeBridgeUnavailableError,
    );
  });
});
