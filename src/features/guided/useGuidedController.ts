import { useCallback, useEffect, useRef, useState } from 'react';
import {
  AppState,
  Linking,
  PermissionsAndroid,
  Platform,
  type AppStateStatus,
} from 'react-native';
import {
  addCameraStateListener,
  addGuidedCaptureCompletedListener,
  addGuidanceUpdatedListener,
  addGuidedSessionUpdatedListener,
  configureGuidedCapture,
  deleteGuidedReference,
  getGuidedCaptureConfig,
  getGuidedSessionAttempts,
  importGuidedReference,
  isNativeCameraAvailable,
  isNativeGuidedAvailable,
  listGuidedReferences,
  listGuidedSessions,
  pickGuidedReferenceImage,
  prepareGuidedReferenceCutout,
  selectActiveGuidedReference,
  startCameraPreview,
  startGuidedSession,
  stopCameraPreview,
  stopGuidedSession,
  triggerManualGuidedCapture,
  updateGuidedReference,
  type CameraLensFacing,
  type GuidanceUpdatedEvent,
  type GuidedAttempt,
  type GuidedCaptureCompletedEvent,
  type GuidedCaptureConfig,
  type GuidedReference,
  type GuidedSession,
} from '../../native';
import type { PermissionStatus } from './types';

const DEFAULT_CAPTURE_CONFIG: GuidedCaptureConfig = {
  autoCaptureEnabled: true,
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
};

function errorMessage(err: unknown, fallback: string): string {
  return err instanceof Error && err.message.length > 0
    ? err.message
    : fallback;
}

async function checkAndroidPermission(
  permission: (typeof PermissionsAndroid.PERMISSIONS)[keyof typeof PermissionsAndroid.PERMISSIONS],
): Promise<boolean> {
  if (Platform.OS !== 'android') {
    return true;
  }
  return PermissionsAndroid.check(permission);
}

async function requestAndroidPermission(
  permission: (typeof PermissionsAndroid.PERMISSIONS)[keyof typeof PermissionsAndroid.PERMISSIONS],
): Promise<PermissionStatus> {
  if (Platform.OS !== 'android') {
    return 'granted';
  }
  const alreadyGranted = await PermissionsAndroid.check(permission);
  if (alreadyGranted) {
    return 'granted';
  }
  const result = await PermissionsAndroid.request(permission);
  if (result === PermissionsAndroid.RESULTS.GRANTED) {
    return 'granted';
  }
  if (result === PermissionsAndroid.RESULTS.NEVER_ASK_AGAIN) {
    return 'blocked';
  }
  return 'denied';
}

function upsertReference(
  list: ReadonlyArray<GuidedReference>,
  updated: GuidedReference,
): GuidedReference[] {
  const index = list.findIndex(reference => reference.id === updated.id);
  if (index < 0) {
    return [updated, ...list];
  }
  const copy = [...list];
  copy[index] = updated;
  return copy;
}

export type GuidedControllerState = {
  nativeCameraAvailable: boolean;
  nativeGuidedAvailable: boolean;
  cameraPermission: PermissionStatus;
  isPreviewActive: boolean;
  lensFacing: CameraLensFacing;
  previewError: string | null;
  references: ReadonlyArray<GuidedReference>;
  activeReferenceId: string | null;
  activeReference: GuidedReference | undefined;
  isLoadingReferences: boolean;
  isImportingReference: boolean;
  preparingReferenceId: string | null;
  referenceError: string | null;
  session: GuidedSession | null;
  attempts: ReadonlyArray<GuidedAttempt>;
  guidance: GuidanceUpdatedEvent | null;
  captureConfig: GuidedCaptureConfig;
  isStartingSession: boolean;
  isStoppingSession: boolean;
  isCapturing: boolean;
  lastCaptureEvent: GuidedCaptureCompletedEvent | null;
  actionError: string | null;
};

export type GuidedControllerActions = {
  requestCameraPermission: () => Promise<void>;
  openAppSettings: () => Promise<void>;
  flipCamera: () => Promise<void>;
  refreshReferences: () => Promise<ReadonlyArray<GuidedReference>>;
  importReferenceFromUri: (
    sourceUri: string,
    title?: string,
  ) => Promise<GuidedReference | null>;
  importReferenceFromPicker: () => Promise<GuidedReference | null>;
  prepareReference: (referenceId: string) => Promise<void>;
  renameReference: (referenceId: string, title: string) => Promise<void>;
  deleteReference: (referenceId: string) => Promise<void>;
  selectReference: (referenceId: string) => Promise<void>;
  startSession: () => Promise<void>;
  stopSession: (completeSession?: boolean) => Promise<void>;
  setAutoCaptureEnabled: (enabled: boolean) => Promise<void>;
  triggerManualCapture: () => Promise<void>;
  clearActionError: () => void;
};

export function useGuidedController(): GuidedControllerState &
  GuidedControllerActions {
  const nativeCameraAvailable = isNativeCameraAvailable();
  const nativeGuidedAvailable = isNativeGuidedAvailable();

  const [cameraPermission, setCameraPermission] = useState<PermissionStatus>(
    Platform.OS === 'android' ? 'checking' : 'granted',
  );
  const [isPreviewActive, setIsPreviewActive] = useState(false);
  const [lensFacing, setLensFacing] = useState<CameraLensFacing>('BACK');
  const [previewError, setPreviewError] = useState<string | null>(null);

  const [references, setReferences] = useState<GuidedReference[]>([]);
  const [activeReferenceId, setActiveReferenceId] = useState<string | null>(
    null,
  );
  const [isLoadingReferences, setIsLoadingReferences] = useState(false);
  const [isImportingReference, setIsImportingReference] = useState(false);
  const [preparingReferenceId, setPreparingReferenceId] = useState<
    string | null
  >(null);
  const [referenceError, setReferenceError] = useState<string | null>(null);

  const [session, setSession] = useState<GuidedSession | null>(null);
  const [attempts, setAttempts] = useState<GuidedAttempt[]>([]);
  const [guidance, setGuidance] = useState<GuidanceUpdatedEvent | null>(null);
  const [captureConfig, setCaptureConfig] = useState<GuidedCaptureConfig>(
    DEFAULT_CAPTURE_CONFIG,
  );
  const [isStartingSession, setIsStartingSession] = useState(false);
  const [isStoppingSession, setIsStoppingSession] = useState(false);
  const [isCapturing, setIsCapturing] = useState(false);
  const [lastCaptureEvent, setLastCaptureEvent] =
    useState<GuidedCaptureCompletedEvent | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);

  const isMountedRef = useRef(true);
  const lensFacingRef = useRef<CameraLensFacing>(lensFacing);
  lensFacingRef.current = lensFacing;
  const isPreviewActiveRef = useRef(isPreviewActive);
  isPreviewActiveRef.current = isPreviewActive;
  const referencesRef = useRef<ReadonlyArray<GuidedReference>>(references);
  referencesRef.current = references;
  const activeReferenceIdRef = useRef<string | null>(activeReferenceId);
  activeReferenceIdRef.current = activeReferenceId;
  const sessionRef = useRef<GuidedSession | null>(session);
  sessionRef.current = session;
  const isCapturingRef = useRef(isCapturing);
  isCapturingRef.current = isCapturing;
  const isImportingRef = useRef(false);
  const activeReference = references.find(
    reference => reference.id === activeReferenceId,
  );

  const startPreviewForFacing = useCallback(
    async (facing: CameraLensFacing) => {
      if (!isNativeCameraAvailable()) {
        return;
      }
      setPreviewError(null);
      try {
        const status = await startCameraPreview({ lensFacing: facing });
        if (!isMountedRef.current) {
          return;
        }
        setIsPreviewActive(status.isPreviewActive);
        if (status.lensFacing === 'FRONT' || status.lensFacing === 'BACK') {
          setLensFacing(status.lensFacing);
          lensFacingRef.current = status.lensFacing;
        }
      } catch (err) {
        if (isMountedRef.current) {
          setPreviewError(errorMessage(err, 'Failed to start camera preview'));
        }
      }
    },
    [],
  );

  const refreshReferences = useCallback(async () => {
    if (!isNativeGuidedAvailable()) {
      return [];
    }
    setIsLoadingReferences(true);
    setReferenceError(null);
    try {
      const list = await listGuidedReferences();
      if (!isMountedRef.current) {
        return [];
      }
      const nextList = [...list];
      setReferences(nextList);
      const currentActive = activeReferenceIdRef.current;
      if (
        !currentActive ||
        !nextList.some(reference => reference.id === currentActive)
      ) {
        const nextActive =
          nextList.find(reference => reference.analysisState === 'READY') ??
          nextList[0];
        activeReferenceIdRef.current = nextActive?.id ?? null;
        setActiveReferenceId(nextActive?.id ?? null);
      }
      return nextList;
    } catch (err) {
      if (isMountedRef.current) {
        setReferenceError(errorMessage(err, 'Failed to load references'));
      }
      return [];
    } finally {
      if (isMountedRef.current) {
        setIsLoadingReferences(false);
      }
    }
  }, []);

  const loadCaptureConfig = useCallback(async () => {
    if (!isNativeGuidedAvailable()) {
      return;
    }
    try {
      const config = await getGuidedCaptureConfig();
      if (isMountedRef.current) {
        setCaptureConfig(config);
      }
    } catch {
      // Keep documented defaults when config cannot be read yet.
    }
  }, []);

  const restoreLatestSession = useCallback(
    async (availableReferences: ReadonlyArray<GuidedReference>) => {
      if (!isNativeGuidedAvailable()) {
        return;
      }
      try {
        const sessions = await listGuidedSessions();
        if (
          !isMountedRef.current ||
          sessions.length === 0 ||
          sessionRef.current != null
        ) {
          return;
        }
        // Re-enter a completed session with history so attempts remain reachable after switching
        // back from Camera mode. Orphaned ACTIVE rows are ignored because no coordinator owns them.
        const restorable =
          sessions.find(
            candidate =>
              candidate.status !== 'ACTIVE' &&
              candidate.attempts.length > 0,
          ) ?? sessions.find(candidate => candidate.status !== 'ACTIVE');
        if (!restorable) {
          return;
        }
        setSession(restorable);
        setAttempts([...restorable.attempts]);
        const restoredReferenceId = restorable.activeReferenceId;
        if (
          restoredReferenceId &&
          availableReferences.some(
            reference => reference.id === restoredReferenceId,
          )
        ) {
          activeReferenceIdRef.current = restoredReferenceId;
          setActiveReferenceId(restoredReferenceId);
        }
      } catch {
        // Session history restoration is best-effort; live capture still works without it.
      }
    },
    [],
  );

  // Permission + preview bootstrap and native event subscriptions.
  useEffect(() => {
    isMountedRef.current = true;
    let active = true;
    const subscriptions: Array<{ remove: () => void }> = [];

    const subscribeGuided = () => {
      if (!isNativeGuidedAvailable()) {
        return;
      }
      try {
        subscriptions.push(
          addGuidanceUpdatedListener(event => {
            if (!isMountedRef.current) return;
            const current = sessionRef.current;
            if (current && current.status === 'ACTIVE') {
              if (event.sessionId && event.sessionId !== current.id) {
                return;
              }
              const activeRefId =
                activeReferenceIdRef.current ?? current.activeReferenceId;
              if (event.referenceId && activeRefId && event.referenceId !== activeRefId) {
                return;
              }
            }
            setGuidance(event);
          }),
        );
        subscriptions.push(
          addGuidedCaptureCompletedListener(event => {
            if (!isMountedRef.current) return;
            setLastCaptureEvent(event);
            if (!event.success && event.errorMessage) {
              setActionError(event.errorMessage);
            }
            const targetSessionId = event.sessionId ?? sessionRef.current?.id;
            if (event.success && targetSessionId) {
              getGuidedSessionAttempts(targetSessionId)
                .then(list => {
                  if (isMountedRef.current) {
                    setAttempts([...list]);
                  }
                })
                .catch(() => undefined);
            }
          }),
        );
        subscriptions.push(
          addGuidedSessionUpdatedListener(event => {
            if (!isMountedRef.current) return;
            const current = sessionRef.current;
            if (current && event.session.id !== current.id) {
              return;
            }
            if (
              event.reason === 'SESSION_STOPPED' &&
              event.session.status === 'ACTIVE'
            ) {
              // Native detaches live sessions without completing them when the active reference is
              // deleted; clear local active state instead of showing a zombie ACTIVE session.
              setSession(null);
              setAttempts([]);
              setGuidance(null);
              return;
            }
            setSession(event.session);
            setAttempts([...event.session.attempts]);
            const nextReferenceId = event.session.activeReferenceId;
            if (
              nextReferenceId &&
              nextReferenceId !== activeReferenceIdRef.current &&
              referencesRef.current.some(
                reference => reference.id === nextReferenceId,
              )
            ) {
              activeReferenceIdRef.current = nextReferenceId;
              setActiveReferenceId(nextReferenceId);
              setGuidance(null);
            }
          }),
        );
      } catch {
        // Event emitter may be unavailable in the mock/test runtime.
      }
    };

    const bootstrap = async () => {
      if (isNativeCameraAvailable()) {
        const status = await requestAndroidPermission(
          PermissionsAndroid.PERMISSIONS.CAMERA,
        );
        if (!active || !isMountedRef.current) {
          return;
        }
        setCameraPermission(status);
        if (status === 'granted') {
          await startPreviewForFacing(lensFacingRef.current);
        }
        try {
          subscriptions.push(
            addCameraStateListener(event => {
              if (!isMountedRef.current) return;
              setIsPreviewActive(event.isPreviewActive);
              if (
                event.lensFacing === 'FRONT' ||
                event.lensFacing === 'BACK'
              ) {
                setLensFacing(event.lensFacing);
                lensFacingRef.current = event.lensFacing;
              }
              if (event.sessionState === 'ERROR' && event.errorMessage) {
                setPreviewError(event.errorMessage);
              } else if (event.sessionState === 'PREVIEWING') {
                setPreviewError(null);
              }
            }),
          );
        } catch {
          // Ignore emitter errors in mock runtime.
        }
      }

      if (isNativeGuidedAvailable()) {
        const [availableReferences] = await Promise.all([
          refreshReferences(),
          loadCaptureConfig(),
        ]);
        if (!active || !isMountedRef.current) {
          return;
        }
        await restoreLatestSession(availableReferences);
      }
    };

    subscribeGuided();
    bootstrap();

    return () => {
      active = false;
      isMountedRef.current = false;
      subscriptions.forEach(sub => {
        try {
          sub.remove();
        } catch {
          // Ignore teardown errors.
        }
      });
      const activeSession = sessionRef.current;
      if (
        isNativeGuidedAvailable() &&
        activeSession &&
        activeSession.status === 'ACTIVE'
      ) {
        stopGuidedSession({
          sessionId: activeSession.id,
          completeSession: true,
        }).catch(() => undefined);
      }
      if (isNativeCameraAvailable()) {
        stopCameraPreview().catch(() => undefined);
      }
    };
  }, [
    loadCaptureConfig,
    refreshReferences,
    restoreLatestSession,
    startPreviewForFacing,
  ]);

  // Re-check camera permission when returning from Android Settings.
  useEffect(() => {
    if (!nativeCameraAvailable || Platform.OS !== 'android') {
      return;
    }
    const handleAppState = async (nextState: AppStateStatus) => {
      if (nextState !== 'active' || !isMountedRef.current) {
        return;
      }
      const hasCamera = await checkAndroidPermission(
        PermissionsAndroid.PERMISSIONS.CAMERA,
      );
      if (!isMountedRef.current) {
        return;
      }
      if (hasCamera) {
        const wasGranted = cameraPermission === 'granted';
        setCameraPermission('granted');
        if (!wasGranted) {
          await startPreviewForFacing(lensFacingRef.current);
        }
      }
    };
    const sub = AppState.addEventListener('change', handleAppState);
    return () => {
      sub.remove();
    };
  }, [cameraPermission, nativeCameraAvailable, startPreviewForFacing]);

  const requestCameraPermission = useCallback(async () => {
    const status = await requestAndroidPermission(
      PermissionsAndroid.PERMISSIONS.CAMERA,
    );
    if (!isMountedRef.current) {
      return;
    }
    setCameraPermission(status);
    if (status === 'granted') {
      await startPreviewForFacing(lensFacingRef.current);
    }
  }, [startPreviewForFacing]);

  const openAppSettings = useCallback(async () => {
    await Linking.openSettings().catch(() => undefined);
  }, []);

  const flipCamera = useCallback(async () => {
    const nextFacing: CameraLensFacing =
      lensFacingRef.current === 'BACK' ? 'FRONT' : 'BACK';
    setLensFacing(nextFacing);
    lensFacingRef.current = nextFacing;
    setGuidance(null);
    await startPreviewForFacing(nextFacing);
  }, [startPreviewForFacing]);

  const performImport = useCallback(
    async (
      sourceUri: string,
      title?: string,
    ): Promise<GuidedReference | null> => {
      const normalizedUri = sourceUri.trim();
      if (!normalizedUri) {
        setActionError('No image was selected.');
        return null;
      }
      const trimmedTitle = title?.trim();
      setActionError(null);
      setReferenceError(null);
      try {
        let imported = await importGuidedReference({
          sourceUri: normalizedUri,
          ...(trimmedTitle ? { title: trimmedTitle } : {}),
        });
        if (!isMountedRef.current) {
          return imported;
        }
        setReferences(prev => upsertReference(prev, imported));

        if (imported.analysisState !== 'READY') {
          setPreparingReferenceId(imported.id);
          try {
            imported = await prepareGuidedReferenceCutout(imported.id);
          } catch (prepareErr) {
            if (isMountedRef.current) {
              setActionError(
                errorMessage(
                  prepareErr,
                  'Reference analysis failed. You can retry from the library.',
                ),
              );
              imported = { ...imported, analysisState: 'FAILED' };
            }
          } finally {
            if (isMountedRef.current) {
              setPreparingReferenceId(null);
            }
          }
        }

        if (!isMountedRef.current) {
          return imported;
        }
        setReferences(prev => upsertReference(prev, imported));
        const currentSession = sessionRef.current;
        if (currentSession && currentSession.status === 'ACTIVE') {
          // Keep the overlay/HUD synchronized with the native coordinator: only switch the live
          // session when the imported reference is READY and the native switch succeeds.
          if (imported.analysisState === 'READY') {
            try {
              const updated = await selectActiveGuidedReference({
                sessionId: currentSession.id,
                referenceId: imported.id,
              });
              if (isMountedRef.current) {
                setSession(updated);
                setAttempts([...updated.attempts]);
                const nextReferenceId =
                  updated.activeReferenceId ?? imported.id;
                activeReferenceIdRef.current = nextReferenceId;
                setActiveReferenceId(nextReferenceId);
                setGuidance(null);
              }
            } catch (err) {
              if (isMountedRef.current) {
                setActionError(
                  errorMessage(
                    err,
                    'Reference imported, but switching the live session failed.',
                  ),
                );
              }
            }
          }
        } else {
          activeReferenceIdRef.current = imported.id;
          setActiveReferenceId(imported.id);
          setGuidance(null);
        }
        return imported;
      } catch (err) {
        if (isMountedRef.current) {
          setActionError(errorMessage(err, 'Failed to import reference photo'));
        }
        return null;
      }
    },
    [],
  );

  const importReferenceFromUri = useCallback(
    async (
      sourceUri: string,
      title?: string,
    ): Promise<GuidedReference | null> => {
      if (!isNativeGuidedAvailable()) {
        setActionError('Guided reference library is unavailable on this device.');
        return null;
      }
      if (isImportingRef.current) {
        return null;
      }
      isImportingRef.current = true;
      setIsImportingReference(true);
      try {
        return await performImport(sourceUri, title);
      } finally {
        isImportingRef.current = false;
        if (isMountedRef.current) {
          setIsImportingReference(false);
        }
      }
    },
    [performImport],
  );

  const importReferenceFromPicker = useCallback(async () => {
    if (!isNativeGuidedAvailable()) {
      setActionError('Guided reference library is unavailable on this device.');
      return null;
    }
    if (isImportingRef.current) {
      return null;
    }
    // Mark busy before opening the picker so rapid double taps cannot launch two documents UIs.
    isImportingRef.current = true;
    setIsImportingReference(true);
    setActionError(null);
    try {
      const uri = await pickGuidedReferenceImage();
      if (!uri) {
        return null;
      }
      return await performImport(uri);
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(errorMessage(err, 'Failed to open image picker'));
      }
      return null;
    } finally {
      isImportingRef.current = false;
      if (isMountedRef.current) {
        setIsImportingReference(false);
      }
    }
  }, [performImport]);

  const prepareReference = useCallback(async (referenceId: string) => {
    if (!isNativeGuidedAvailable()) {
      return;
    }
    setPreparingReferenceId(referenceId);
    setActionError(null);
    setReferenceError(null);
    try {
      const updated = await prepareGuidedReferenceCutout(referenceId);
      if (isMountedRef.current) {
        setReferences(prev => upsertReference(prev, updated));
      }
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(errorMessage(err, 'Reference analysis failed'));
      }
    } finally {
      if (isMountedRef.current) {
        setPreparingReferenceId(null);
      }
    }
  }, []);

  const renameReference = useCallback(
    async (referenceId: string, title: string) => {
      if (!isNativeGuidedAvailable()) {
        return;
      }
      const nextTitle = title.trim();
      if (!nextTitle) {
        setActionError('Reference title cannot be empty.');
        return;
      }
      setActionError(null);
      try {
        const updated = await updateGuidedReference({
          referenceId,
          title: nextTitle,
        });
        if (isMountedRef.current) {
          setReferences(prev => upsertReference(prev, updated));
        }
      } catch (err) {
        if (isMountedRef.current) {
          setActionError(errorMessage(err, 'Failed to rename reference'));
        }
      }
    },
    [],
  );

  const deleteReference = useCallback(async (referenceId: string) => {
    if (!isNativeGuidedAvailable()) {
      return;
    }
    const wasActiveReference = activeReferenceIdRef.current === referenceId;
    const hadActiveSession = sessionRef.current?.status === 'ACTIVE';
    setActionError(null);
    try {
      const deleted = await deleteGuidedReference(referenceId);
      if (!isMountedRef.current || !deleted) {
        return;
      }
      const remaining = referencesRef.current.filter(
        reference => reference.id !== referenceId,
      );
      setReferences(remaining);
      if (wasActiveReference || activeReferenceIdRef.current === referenceId) {
        const nextActive =
          remaining.find(reference => reference.analysisState === 'READY') ??
          remaining[0];
        activeReferenceIdRef.current = nextActive?.id ?? null;
        setActiveReferenceId(nextActive?.id ?? null);
        setGuidance(null);
        if (hadActiveSession || sessionRef.current?.status === 'ACTIVE') {
          setSession(null);
          setAttempts([]);
        }
      }
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(errorMessage(err, 'Failed to delete reference'));
      }
    }
  }, []);

  const selectReference = useCallback(async (referenceId: string) => {
    if (!isNativeGuidedAvailable()) {
      return;
    }
    const target = referencesRef.current.find(
      reference => reference.id === referenceId,
    );
    if (!target) {
      return;
    }
    setActionError(null);
    const currentSession = sessionRef.current;
    if (currentSession && currentSession.status === 'ACTIVE') {
      if (target.analysisState !== 'READY') {
        setActionError(
          'Analyze this reference before switching it into the live session.',
        );
        return;
      }
      try {
        const updated = await selectActiveGuidedReference({
          sessionId: currentSession.id,
          referenceId,
        });
        if (!isMountedRef.current) {
          return;
        }
        setSession(updated);
        setAttempts([...updated.attempts]);
        activeReferenceIdRef.current = referenceId;
        setActiveReferenceId(referenceId);
        setGuidance(null);
      } catch (err) {
        if (isMountedRef.current) {
          setActionError(
            errorMessage(err, 'Failed to switch the active reference'),
          );
        }
      }
      return;
    }
    activeReferenceIdRef.current = referenceId;
    setActiveReferenceId(referenceId);
    setGuidance(null);
  }, []);

  const startSession = useCallback(async () => {
    if (!isNativeGuidedAvailable()) {
      setActionError('Guided session engine is unavailable on this device.');
      return;
    }
    if (sessionRef.current?.status === 'ACTIVE' || isStartingSession) {
      return;
    }
    const list = referencesRef.current;
    const active =
      list.find(reference => reference.id === activeReferenceIdRef.current) ??
      list[0];
    if (!active) {
      setActionError('Import a reference photo before starting a session.');
      return;
    }
    if (active.analysisState !== 'READY') {
      setActionError('Analyze the reference pose before starting a session.');
      return;
    }
    if (!isPreviewActiveRef.current) {
      setActionError('Wait for the camera preview to become active.');
      return;
    }
    const referenceIds = list
      .map(reference => reference.id)
      .filter(id => id.length > 0);
    setIsStartingSession(true);
    setActionError(null);
    try {
      const started = await startGuidedSession({
        ...(referenceIds.length > 0
          ? { referenceIds }
          : { referenceIds: [active.id] }),
        activeReferenceId: active.id,
        targetFps: 20,
      });
      if (!isMountedRef.current) {
        // The screen unmounted while startGuidedSession was in flight; detach the native runtime
        // so the guided frame stream does not leak after a mode switch.
        stopGuidedSession({
          sessionId: started.id,
          completeSession: true,
        }).catch(() => undefined);
        return;
      }
      setSession(started);
      setAttempts([...started.attempts]);
      const nextReferenceId = started.activeReferenceId ?? active.id;
      activeReferenceIdRef.current = nextReferenceId;
      setActiveReferenceId(nextReferenceId);
      setGuidance(null);
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(errorMessage(err, 'Failed to start guided session'));
      }
    } finally {
      if (isMountedRef.current) {
        setIsStartingSession(false);
      }
    }
  }, [isStartingSession]);

  const stopSession = useCallback(async (completeSession = true) => {
    if (!isNativeGuidedAvailable()) {
      return;
    }
    const current = sessionRef.current;
    if (!current || current.status !== 'ACTIVE') {
      return;
    }
    setIsStoppingSession(true);
    setActionError(null);
    try {
      const stopped = await stopGuidedSession({
        sessionId: current.id,
        completeSession,
      });
      if (!isMountedRef.current) {
        return;
      }
      setSession(stopped);
      setAttempts([...stopped.attempts]);
      setGuidance(null);
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(errorMessage(err, 'Failed to stop guided session'));
      }
    } finally {
      if (isMountedRef.current) {
        setIsStoppingSession(false);
      }
    }
  }, []);

  const setAutoCaptureEnabled = useCallback(async (enabled: boolean) => {
    if (!isNativeGuidedAvailable()) {
      return;
    }
    setActionError(null);
    try {
      const updated = await configureGuidedCapture({
        autoCaptureEnabled: enabled,
      });
      if (isMountedRef.current) {
        setCaptureConfig(updated);
      }
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(
          errorMessage(err, 'Failed to update auto-capture setting'),
        );
      }
    }
  }, []);

  const triggerManualCapture = useCallback(async () => {
    if (!isNativeGuidedAvailable()) {
      setActionError('Guided session engine is unavailable on this device.');
      return;
    }
    const current = sessionRef.current;
    if (!current || current.status !== 'ACTIVE') {
      setActionError('Start a guided session before capturing.');
      return;
    }
    if (isCapturingRef.current) {
      return;
    }
    setIsCapturing(true);
    setActionError(null);
    try {
      const triggered = await triggerManualGuidedCapture();
      if (!triggered && isMountedRef.current) {
        setActionError('Guided capture is not ready yet.');
      }
    } catch (err) {
      if (isMountedRef.current) {
        setActionError(errorMessage(err, 'Manual guided capture failed'));
      }
    } finally {
      if (isMountedRef.current) {
        setIsCapturing(false);
      }
    }
  }, []);

  const clearActionError = useCallback(() => {
    setActionError(null);
  }, []);

  return {
    nativeCameraAvailable,
    nativeGuidedAvailable,
    cameraPermission,
    isPreviewActive,
    lensFacing,
    previewError,
    references,
    activeReferenceId,
    activeReference,
    isLoadingReferences,
    isImportingReference,
    preparingReferenceId,
    referenceError,
    session,
    attempts,
    guidance,
    captureConfig,
    isStartingSession,
    isStoppingSession,
    isCapturing,
    lastCaptureEvent,
    actionError,
    requestCameraPermission,
    openAppSettings,
    flipCamera,
    refreshReferences,
    importReferenceFromUri,
    importReferenceFromPicker,
    prepareReference,
    renameReference,
    deleteReference,
    selectReference,
    startSession,
    stopSession,
    setAutoCaptureEnabled,
    triggerManualCapture,
    clearActionError,
  };
}
