import React, { useEffect } from 'react';
import { PermissionsAndroid, Platform } from 'react-native';
import ReactTestRenderer from 'react-test-renderer';
import * as camera from '../../../native/camera';
import * as guided from '../../../native/guided';
import type {
  GuidanceUpdatedEvent,
  GuidedAttempt,
  GuidedCaptureConfig,
  GuidedReference,
  GuidedSession,
} from '../../../native';
import { useGuidedController } from '../useGuidedController';

function buildReference(
  overrides: Partial<GuidedReference> = {},
): GuidedReference {
  return {
    id: 'ref_ready',
    title: 'Golden Hour',
    imageUri: 'file:///managed/ref_ready/source.jpg',
    thumbnailUri: 'file:///managed/ref_ready/thumb.jpg',
    widthPx: 1200,
    heightPx: 1600,
    aspectRatio: 0.75,
    tags: [],
    analysisState: 'READY',
    signature: {
      schemaVersion: 1,
      confidence: 0.9,
      landmarkCount: 33,
      personMaskUri: 'file:///managed/ref_ready/person_mask.png',
    },
    createdAtMs: 1,
    updatedAtMs: 2,
    ...overrides,
  };
}

function buildConfig(
  overrides: Partial<GuidedCaptureConfig> = {},
): GuidedCaptureConfig {
  return {
    autoCaptureEnabled: false,
    captureThreshold: 0.78,
    captureExitThreshold: 0.65,
    stabilityHoldMs: 800,
    countdownMs: 1500,
    cooldownMs: 3000,
    minPoseConfidence: 0.45,
    smoothingAlpha: 0.35,
    cueHysteresisRatio: 0.65,
    horizontalTolerance: 0.07,
    verticalTolerance: 0.07,
    scaleTolerance: 0.18,
    ...overrides,
  };
}

function buildAttempt(overrides: Partial<GuidedAttempt> = {}): GuidedAttempt {
  return {
    attemptId: 'attempt_1',
    mediaUri: 'content://media/attempt_1',
    capturedAtMs: 1000,
    matchScore: 0.86,
    autoCaptured: false,
    lensFacing: 'BACK',
    ...overrides,
  };
}

function buildSession(
  overrides: Partial<GuidedSession> = {},
): GuidedSession {
  return {
    id: 'session_1',
    title: 'Guided Session',
    referenceIds: ['ref_ready', 'ref_pending'],
    activeReferenceId: 'ref_ready',
    attempts: [],
    status: 'ACTIVE',
    startedAtMs: 100,
    updatedAtMs: 200,
    ...overrides,
  };
}

type ControllerSnapshot = ReturnType<typeof useGuidedController>;

function ControllerHarness({
  onUpdate,
}: {
  onUpdate: (ctrl: ControllerSnapshot) => void;
}) {
  const ctrl = useGuidedController();
  useEffect(() => {
    onUpdate(ctrl);
  }, [ctrl, onUpdate]);
  return null;
}

async function flushPromises() {
  for (let i = 0; i < 8; i += 1) {
    await Promise.resolve();
  }
}

type EventHandlers = {
  guidance?: (event: GuidanceUpdatedEvent) => void;
  capture?: (event: guided.GuidedCaptureCompletedEvent) => void;
  session?: (event: guided.GuidedSessionUpdatedEvent) => void;
};

function setupBridgeMocks(overrides: {
  references?: GuidedReference[];
  config?: GuidedCaptureConfig;
  importedReference?: GuidedReference;
  preparedReference?: GuidedReference;
} = {}) {
  const references = overrides.references ?? [
    buildReference(),
    buildReference({
      id: 'ref_pending',
      title: 'Pending Ref',
      imageUri: 'file:///managed/ref_pending/source.jpg',
      thumbnailUri: 'file:///managed/ref_pending/thumb.jpg',
      analysisState: 'PENDING',
      signature: undefined,
    }),
  ];
  const config = overrides.config ?? buildConfig();
  const events: EventHandlers = {};

  jest.spyOn(PermissionsAndroid, 'check').mockResolvedValue(true);
  jest.spyOn(PermissionsAndroid, 'request').mockResolvedValue(
    PermissionsAndroid.RESULTS.GRANTED,
  );
  jest.spyOn(camera, 'isNativeCameraAvailable').mockReturnValue(true);
  jest.spyOn(camera, 'startCameraPreview').mockImplementation(async opts => ({
    isPreviewActive: true,
    activeCameraId: opts?.lensFacing === 'FRONT' ? '1' : '0',
    lensFacing: opts?.lensFacing ?? 'BACK',
    hasAttachedSurface: true,
    hasBoundImageCapture: true,
    hasBoundVideoCapture: true,
    sessionState: 'PREVIEWING',
  }));
  jest.spyOn(camera, 'stopCameraPreview').mockResolvedValue({
    isPreviewActive: false,
    hasAttachedSurface: false,
    hasBoundImageCapture: false,
    sessionState: 'IDLE',
  });
  jest
    .spyOn(camera, 'addCameraStateListener')
    .mockReturnValue({ remove: jest.fn() });

  jest.spyOn(guided, 'isNativeGuidedAvailable').mockReturnValue(true);
  jest.spyOn(guided, 'listGuidedReferences').mockResolvedValue(references);
  jest.spyOn(guided, 'getGuidedCaptureConfig').mockResolvedValue(config);
  jest
    .spyOn(guided, 'pickGuidedReferenceImage')
    .mockResolvedValue('content://picker/42');
  const imported =
    overrides.importedReference ??
    buildReference({
      id: 'ref_imported',
      title: 'Imported',
      imageUri: 'file:///managed/ref_imported/source.jpg',
      thumbnailUri: 'file:///managed/ref_imported/thumb.jpg',
      analysisState: 'PENDING',
      signature: undefined,
    });
  const prepared =
    overrides.preparedReference ??
    buildReference({
      ...imported,
      analysisState: 'READY',
      signature: {
        schemaVersion: 1,
        confidence: 0.88,
        landmarkCount: 33,
        personMaskUri: 'file:///managed/ref_imported/person_mask.png',
      },
    });
  jest.spyOn(guided, 'importGuidedReference').mockResolvedValue(imported);
  jest
    .spyOn(guided, 'prepareGuidedReferenceCutout')
    .mockResolvedValue(prepared);
  jest
    .spyOn(guided, 'updateGuidedReference')
    .mockImplementation(async request => ({
      ...prepared,
      id: request.referenceId,
      title: request.title ?? 'Renamed',
    }));
  jest.spyOn(guided, 'deleteGuidedReference').mockResolvedValue(true);
  jest
    .spyOn(guided, 'selectActiveGuidedReference')
    .mockImplementation(async request =>
      buildSession({
        activeReferenceId: request.referenceId,
      }),
    );
  jest.spyOn(guided, 'startGuidedSession').mockResolvedValue(buildSession());
  jest
    .spyOn(guided, 'stopGuidedSession')
    .mockResolvedValue(buildSession({ status: 'COMPLETED', completedAtMs: 500 }));
  jest
    .spyOn(guided, 'configureGuidedCapture')
    .mockImplementation(async patch => ({ ...config, ...patch }));
  jest.spyOn(guided, 'triggerManualGuidedCapture').mockResolvedValue(true);
  jest
    .spyOn(guided, 'getGuidedSessionAttempts')
    .mockResolvedValue([buildAttempt()]);
  jest.spyOn(guided, 'listGuidedSessions').mockResolvedValue([]);
  jest
    .spyOn(guided, 'addGuidanceUpdatedListener')
    .mockImplementation(listener => {
      events.guidance = listener;
      return { remove: jest.fn() };
    });
  jest
    .spyOn(guided, 'addGuidedCaptureCompletedListener')
    .mockImplementation(listener => {
      events.capture = listener;
      return { remove: jest.fn() };
    });
  jest
    .spyOn(guided, 'addGuidedSessionUpdatedListener')
    .mockImplementation(listener => {
      events.session = listener;
      return { remove: jest.fn() };
    });

  return { references, config, events, imported, prepared };
}

describe('useGuidedController hook', () => {
  const originalPlatformOs = Platform.OS;

  beforeEach(() => {
    Object.defineProperty(Platform, 'OS', {
      configurable: true,
      value: 'android',
    });
  });

  afterEach(() => {
    Object.defineProperty(Platform, 'OS', {
      configurable: true,
      value: originalPlatformOs,
    });
    jest.restoreAllMocks();
  });

  async function mountController() {
    let latest: ControllerSnapshot | undefined;
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <ControllerHarness
          onUpdate={ctrl => {
            latest = ctrl;
          }}
        />,
      );
      await flushPromises();
    });
    return {
      get latest() {
        if (!latest) throw new Error('Controller not mounted');
        return latest;
      },
      renderer,
    };
  }

  it('bootstraps camera preview, references, config, session lifecycle, and events', async () => {
    const mocks = setupBridgeMocks();
    const mounted = await mountController();

    expect(PermissionsAndroid.check).toHaveBeenCalled();
    expect(camera.startCameraPreview).toHaveBeenCalledWith({
      lensFacing: 'BACK',
    });
    expect(mounted.latest.isPreviewActive).toBe(true);
    expect(mounted.latest.nativeCameraAvailable).toBe(true);
    expect(mounted.latest.nativeGuidedAvailable).toBe(true);
    expect(mounted.latest.references).toHaveLength(2);
    expect(mounted.latest.activeReferenceId).toBe('ref_ready');
    expect(mounted.latest.activeReference?.title).toBe('Golden Hour');
    expect(mounted.latest.captureConfig).toEqual(mocks.config);

    await ReactTestRenderer.act(async () => {
      await mounted.latest.startSession();
    });
    expect(guided.startGuidedSession).toHaveBeenCalledWith({
      referenceIds: ['ref_ready', 'ref_pending'],
      activeReferenceId: 'ref_ready',
      targetFps: 20,
    });
    expect(mounted.latest.session?.status).toBe('ACTIVE');

    const guidanceEvent: GuidanceUpdatedEvent = {
      sessionId: 'session_1',
      referenceId: 'ref_ready',
      timestampMs: 10,
      overallScore: 0.88,
      confidence: 0.8,
      distanceCue: 'GOOD',
      horizontalCue: 'CENTERED',
      verticalCue: 'CENTERED',
      autoCaptureState: 'ALIGNING',
    };
    await ReactTestRenderer.act(async () => {
      mocks.events.guidance?.(guidanceEvent);
    });
    expect(mounted.latest.guidance).toEqual(guidanceEvent);

    const attempt = buildAttempt();
    const completedSession = buildSession({ attempts: [attempt] });
    await ReactTestRenderer.act(async () => {
      mocks.events.session?.({
        session: completedSession,
        reason: 'ATTEMPT_RECORDED',
        timestampMs: 20,
      });
      mocks.events.capture?.({
        sessionId: 'session_1',
        attemptId: 'attempt_1',
        automatic: false,
        success: true,
        matchScore: 0.86,
        mediaUri: attempt.mediaUri,
        timestampMs: 21,
      });
      await flushPromises();
    });
    expect(mounted.latest.attempts).toHaveLength(1);
    expect(mounted.latest.lastCaptureEvent?.success).toBe(true);
    expect(guided.getGuidedSessionAttempts).toHaveBeenCalledWith('session_1');

    await ReactTestRenderer.act(async () => {
      await mounted.latest.setAutoCaptureEnabled(true);
    });
    expect(guided.configureGuidedCapture).toHaveBeenCalledWith({
      autoCaptureEnabled: true,
    });
    expect(mounted.latest.captureConfig.autoCaptureEnabled).toBe(true);

    await ReactTestRenderer.act(async () => {
      await mounted.latest.triggerManualCapture();
    });
    expect(guided.triggerManualGuidedCapture).toHaveBeenCalledTimes(1);

    await ReactTestRenderer.act(async () => {
      await mounted.latest.flipCamera();
    });
    expect(camera.startCameraPreview).toHaveBeenLastCalledWith({
      lensFacing: 'FRONT',
    });
    expect(mounted.latest.lensFacing).toBe('FRONT');

    await ReactTestRenderer.act(async () => {
      await mounted.latest.stopSession();
    });
    expect(guided.stopGuidedSession).toHaveBeenCalledWith({
      sessionId: 'session_1',
      completeSession: true,
    });
    expect(mounted.latest.session?.status).toBe('COMPLETED');

    await ReactTestRenderer.act(async () => {
      mounted.renderer?.unmount();
      await flushPromises();
    });
    expect(camera.stopCameraPreview).toHaveBeenCalled();
  });

  it('imports and prepares references, renames, switches mid-session, and deletes', async () => {
    const mocks = setupBridgeMocks();
    const mounted = await mountController();

    const importResult: { value: GuidedReference | null } = { value: null };
    await ReactTestRenderer.act(async () => {
      importResult.value = await mounted.latest.importReferenceFromPicker();
    });
    expect(guided.pickGuidedReferenceImage).toHaveBeenCalledTimes(1);
    expect(guided.importGuidedReference).toHaveBeenCalledWith({
      sourceUri: 'content://picker/42',
    });
    expect(guided.prepareGuidedReferenceCutout).toHaveBeenCalledWith(
      'ref_imported',
    );
    expect(importResult.value?.analysisState).toBe('READY');
    expect(mounted.latest.activeReferenceId).toBe('ref_imported');
    expect(
      mounted.latest.references.find(ref => ref.id === 'ref_imported')
        ?.analysisState,
    ).toBe('READY');

    await ReactTestRenderer.act(async () => {
      await mounted.latest.renameReference('ref_imported', ' Sunset ');
    });
    expect(guided.updateGuidedReference).toHaveBeenCalledWith({
      referenceId: 'ref_imported',
      title: 'Sunset',
    });
    expect(mounted.latest.activeReference?.title).toBe('Sunset');

    await ReactTestRenderer.act(async () => {
      await mounted.latest.startSession();
    });
    expect(mounted.latest.session?.status).toBe('ACTIVE');

    await ReactTestRenderer.act(async () => {
      await mounted.latest.selectReference('ref_ready');
    });
    expect(guided.selectActiveGuidedReference).toHaveBeenCalledWith({
      sessionId: 'session_1',
      referenceId: 'ref_ready',
    });
    expect(mounted.latest.activeReferenceId).toBe('ref_ready');

    await ReactTestRenderer.act(async () => {
      await mounted.latest.selectReference('ref_pending');
    });
    expect(guided.selectActiveGuidedReference).toHaveBeenCalledTimes(1);
    expect(mounted.latest.actionError).toContain('Analyze this reference');

    await ReactTestRenderer.act(async () => {
      await mounted.latest.prepareReference('ref_pending');
    });
    expect(guided.prepareGuidedReferenceCutout).toHaveBeenCalledWith(
      'ref_pending',
    );

    await ReactTestRenderer.act(async () => {
      await mounted.latest.deleteReference('ref_imported');
    });
    expect(guided.deleteGuidedReference).toHaveBeenCalledWith('ref_imported');
    expect(
      mounted.latest.references.some(ref => ref.id === 'ref_imported'),
    ).toBe(false);
    expect(mocks.references.length).toBe(2);

    await ReactTestRenderer.act(async () => {
      await mounted.latest.deleteReference('ref_ready');
    });
    expect(mounted.latest.session).toBeNull();

    await ReactTestRenderer.act(async () => {
      mounted.renderer?.unmount();
      await flushPromises();
    });
  });

  it('surfaces picker cancel and guided capture errors without losing state', async () => {
    setupBridgeMocks();
    jest.spyOn(guided, 'pickGuidedReferenceImage').mockResolvedValue(undefined);
    const mounted = await mountController();

    await ReactTestRenderer.act(async () => {
      const result = await mounted.latest.importReferenceFromPicker();
      expect(result).toBeNull();
    });
    expect(guided.importGuidedReference).not.toHaveBeenCalled();

    await ReactTestRenderer.act(async () => {
      await mounted.latest.triggerManualCapture();
    });
    expect(mounted.latest.actionError).toContain('Start a guided session');

    await ReactTestRenderer.act(async () => {
      await mounted.latest.setAutoCaptureEnabled(true);
      await mounted.latest.stopSession();
    });
    expect(guided.configureGuidedCapture).toHaveBeenCalled();
    expect(guided.stopGuidedSession).not.toHaveBeenCalled();
  });

  it('clears a zombie ACTIVE session when native emits SESSION_STOPPED', async () => {
    const mocks = setupBridgeMocks();
    const mounted = await mountController();

    await ReactTestRenderer.act(async () => {
      await mounted.latest.startSession();
    });
    expect(mounted.latest.session?.status).toBe('ACTIVE');

    await ReactTestRenderer.act(async () => {
      mocks.events.session?.({
        session: buildSession({
          id: 'session_1',
          activeReferenceId: 'ref_ready',
          referenceIds: ['ref_ready'],
          status: 'ACTIVE',
        }),
        reason: 'SESSION_STOPPED',
        timestampMs: 200,
      });
    });
    expect(mounted.latest.session).toBeNull();
    expect(mounted.latest.attempts).toHaveLength(0);
    expect(mounted.latest.guidance).toBeNull();

    await ReactTestRenderer.act(async () => {
      mounted.renderer?.unmount();
      await flushPromises();
    });
  });

  it('guards the picker against double taps and imports only once', async () => {
    setupBridgeMocks();
    let resolvePicker: ((uri: string | undefined) => void) | undefined;
    const pickerSpy = jest
      .spyOn(guided, 'pickGuidedReferenceImage')
      .mockImplementation(
        () =>
          new Promise<string | undefined>(resolve => {
            resolvePicker = resolve;
          }),
      );
    const mounted = await mountController();

    const results: Array<GuidedReference | null> = [];
    let first: Promise<GuidedReference | null> | undefined;
    let second: Promise<GuidedReference | null> | undefined;
    await ReactTestRenderer.act(async () => {
      first = mounted.latest.importReferenceFromPicker();
      second = mounted.latest.importReferenceFromPicker();
      await flushPromises();
    });
    expect(mounted.latest.isImportingReference).toBe(true);
    expect(pickerSpy).toHaveBeenCalledTimes(1);

    await ReactTestRenderer.act(async () => {
      resolvePicker?.(undefined);
      const firstResult = await first;
      const secondResult = await second;
      results.push(
        firstResult ?? null,
        secondResult ?? null,
      );
      await flushPromises();
    });
    expect(results).toEqual([null, null]);
    expect(guided.importGuidedReference).not.toHaveBeenCalled();
    expect(mounted.latest.isImportingReference).toBe(false);

    await ReactTestRenderer.act(async () => {
      mounted.renderer?.unmount();
      await flushPromises();
    });
  });

  it('restores the latest completed session history on mount', async () => {
    setupBridgeMocks();
    const attempt = buildAttempt();
    const completed = buildSession({
      status: 'COMPLETED',
      completedAtMs: 900,
      attempts: [attempt],
    });
    jest
      .spyOn(guided, 'listGuidedSessions')
      .mockResolvedValue([buildSession({ id: 'session_active' }), completed]);
    const mounted = await mountController();

    expect(mounted.latest.session?.id).toBe('session_1');
    expect(mounted.latest.session?.status).toBe('COMPLETED');
    expect(mounted.latest.attempts).toHaveLength(1);
    expect(mounted.latest.attempts[0].attemptId).toBe('attempt_1');

    await ReactTestRenderer.act(async () => {
      mounted.renderer?.unmount();
      await flushPromises();
    });
  });

  it('switches the native session when a READY reference is imported mid-session', async () => {
    setupBridgeMocks();
    const selectSpy = jest
      .spyOn(guided, 'selectActiveGuidedReference')
      .mockResolvedValue(
        buildSession({
          referenceIds: ['ref_ready', 'ref_pending', 'ref_imported'],
          activeReferenceId: 'ref_imported',
        }),
      );
    const mounted = await mountController();
    await ReactTestRenderer.act(async () => {
      await mounted.latest.startSession();
    });

    await ReactTestRenderer.act(async () => {
      await mounted.latest.importReferenceFromUri('content://picker/77');
    });
    expect(selectSpy).toHaveBeenCalledWith({
      sessionId: 'session_1',
      referenceId: 'ref_imported',
    });
    expect(mounted.latest.activeReferenceId).toBe('ref_imported');
    expect(mounted.latest.session?.activeReferenceId).toBe('ref_imported');

    await ReactTestRenderer.act(async () => {
      mounted.renderer?.unmount();
      await flushPromises();
    });
  });

  it('keeps the active session reference when a mid-session import fails analysis', async () => {
    setupBridgeMocks();
    jest
      .spyOn(guided, 'prepareGuidedReferenceCutout')
      .mockRejectedValue(new Error('pose extraction failed'));
    const selectSpy = jest.spyOn(guided, 'selectActiveGuidedReference');
    const mounted = await mountController();
    await ReactTestRenderer.act(async () => {
      await mounted.latest.startSession();
    });

    await ReactTestRenderer.act(async () => {
      await mounted.latest.importReferenceFromUri('content://picker/78');
    });
    expect(selectSpy).not.toHaveBeenCalled();
    expect(mounted.latest.activeReferenceId).toBe('ref_ready');
    expect(mounted.latest.session?.activeReferenceId).toBe('ref_ready');
    expect(
      mounted.latest.references.find(ref => ref.id === 'ref_imported')
        ?.analysisState,
    ).toBe('FAILED');

    await ReactTestRenderer.act(async () => {
      mounted.renderer?.unmount();
      await flushPromises();
    });
  });

  it('stops a guided session that finishes starting after the screen unmounted', async () => {
    setupBridgeMocks();
    let resolveStart: ((session: GuidedSession) => void) | undefined;
    jest
      .spyOn(guided, 'startGuidedSession')
      .mockImplementation(
        () =>
          new Promise<GuidedSession>(resolve => {
            resolveStart = resolve;
          }),
      );
    const mounted = await mountController();
    let startPromise: Promise<void> | undefined;
    await ReactTestRenderer.act(async () => {
      startPromise = mounted.latest.startSession();
      await flushPromises();
    });
    expect(mounted.latest.isStartingSession).toBe(true);

    await ReactTestRenderer.act(async () => {
      mounted.renderer?.unmount();
      await flushPromises();
    });
    await ReactTestRenderer.act(async () => {
      resolveStart?.(buildSession());
      await startPromise;
      await flushPromises();
    });
    expect(guided.stopGuidedSession).toHaveBeenCalledWith({
      sessionId: 'session_1',
      completeSession: true,
    });
  });

  it('ignores guidance events from a stale reference while a session is active', async () => {
    const mocks = setupBridgeMocks();
    const mounted = await mountController();
    await ReactTestRenderer.act(async () => {
      await mounted.latest.startSession();
    });
    await ReactTestRenderer.act(async () => {
      mocks.events.guidance?.({
        sessionId: 'session_1',
        referenceId: 'ref_old',
        timestampMs: 10,
        overallScore: 0.9,
        confidence: 0.9,
        distanceCue: 'GOOD',
        horizontalCue: 'CENTERED',
        verticalCue: 'CENTERED',
        autoCaptureState: 'DISABLED',
      });
    });
    expect(mounted.latest.guidance).toBeNull();

    await ReactTestRenderer.act(async () => {
      mounted.renderer?.unmount();
      await flushPromises();
    });
  });


  it('defaults auto-capture to the native runtime default until config resolves', async () => {
    setupBridgeMocks();
    let resolveConfig: ((config: GuidedCaptureConfig) => void) | undefined;
    jest
      .spyOn(guided, 'getGuidedCaptureConfig')
      .mockImplementation(
        () =>
          new Promise<GuidedCaptureConfig>(resolve => {
            resolveConfig = resolve;
          }),
      );
    const mounted = await mountController();
    expect(mounted.latest.captureConfig.autoCaptureEnabled).toBe(true);

    await ReactTestRenderer.act(async () => {
      resolveConfig?.(buildConfig({ autoCaptureEnabled: false }));
      await flushPromises();
    });
    expect(mounted.latest.captureConfig.autoCaptureEnabled).toBe(false);

    await ReactTestRenderer.act(async () => {
      mounted.renderer?.unmount();
      await flushPromises();
    });
  });


  it('does not overwrite a newly started session when history restoration resolves late', async () => {
    setupBridgeMocks();
    let resolveSessions: ((sessions: GuidedSession[]) => void) | undefined;
    jest
      .spyOn(guided, 'listGuidedSessions')
      .mockImplementation(
        () =>
          new Promise<GuidedSession[]>(resolve => {
            resolveSessions = resolve;
          }),
      );
    const mounted = await mountController();

    await ReactTestRenderer.act(async () => {
      await mounted.latest.startSession();
    });
    expect(mounted.latest.session?.status).toBe('ACTIVE');

    await ReactTestRenderer.act(async () => {
      resolveSessions?.([
        buildSession({
          id: 'session_old',
          status: 'COMPLETED',
          completedAtMs: 900,
          attempts: [buildAttempt()],
        }),
      ]);
      await flushPromises();
    });
    expect(mounted.latest.session?.id).toBe('session_1');
    expect(mounted.latest.session?.status).toBe('ACTIVE');

    await ReactTestRenderer.act(async () => {
      mounted.renderer?.unmount();
      await flushPromises();
    });
  });

});
