# AI Phase Review: Phase E — Guided Photography UI, Reference Overlay & Session Compare (`src/features/guided`, `src/shared`, `App.tsx`) (Round 1/2)

- **Timestamp:** 2026-12-14T19:47:47.784Z
- **Spec:** `docs/roadmap/03-guided-photography.md`
- **Git Baseline:** `HEAD` (HEAD `712720c`)
- **Reviewer:** `gemini-4-hydrogen-high` (effort `high`, read-only `--mode plan`)
- **Phase Status:** **changes_required** (model raw status=`changes_required`, verification_passed=true)
- **Counts:** critical=0, high=0, medium=1, low=2, informational=0, blocking=1
- **Findings State:** `docs/reviews/03-guided-photography-phase-e-findings.json`
- **Conversation ID:** `0476e55b-f1e2-483b-856b-03c35846aa23`

## Summary
Read-only Phase E review found one blocking medium correctness defect in `useGuidedController.ts` where importing a reference while a guided session is active switches the UI's `activeReferenceId` without switching the native `GuidedSessionCoordinator` (or checking `READY` readiness), plus two non-blocking edge-case findings. Deterministic verification (`npm run verify` and `./gradlew testDebugUnitTest assembleDebug`) passed.

## Spec Compliance
Phase E satisfies top-level Camera/Guided mode switching in App.tsx and src/shared/ without cross-feature imports, Reference Library UI with native ACTION_OPEN_DOCUMENT picker (`pickReferenceImage`), translucent Reference Overlay with full/cutout modes and gesture/slider transform controls, Live Guidance HUD, Session Compare modal (split reveal and side-by-side), and Jest unit/component coverage. One mid-session reference import synchronization defect in `useGuidedController.ts` prevents full approval.

## Verification Assessment
Deterministic verification passed in full: `npm run verify` exited 0 (17 Jest suites, 80 tests passed; TypeScript and ESLint clean, confirming module boundary isolation) and `cd android && ./gradlew testDebugUnitTest assembleDebug` exited 0 (BUILD SUCCESSFUL, verifying `NativeGuidedSpec` codegen and unit tests).

## Deterministic Verification Output
```text
### JS/TS Verify (`npm run verify`) -> exit 0
> jest --watchAll=false

PASS src/features/guided/__tests__/GuidanceHud.test.tsx
PASS src/features/guided/__tests__/useGuidedController.test.tsx
PASS src/features/camera/__tests__/useCameraController.test.tsx
PASS src/features/camera/__tests__/cameraGeometry.test.ts
PASS src/native/__tests__/guided.test.ts
PASS src/native/__tests__/CameraPreviewContainer.test.tsx
PASS src/features/guided/__tests__/guidedGeometry.test.ts
PASS src/native/__tests__/diagnostics.test.ts
PASS src/native/__tests__/camera.test.ts
PASS src/shared/__tests__/uiPrimitives.test.tsx
PASS src/features/guided/__tests__/OverlayControls.test.tsx
PASS src/features/guided/__tests__/ReferenceLibraryModal.test.tsx
PASS src/features/guided/__tests__/SessionCompareModal.test.tsx
PASS __tests__/AppNavigation.test.tsx
PASS __tests__/App.test.tsx
PASS src/features/guided/__tests__/GuidedScreen.test.tsx
PASS src/features/camera/__tests__/CameraScreen.test.tsx

Test Suites: 17 passed, 17 total
Tests:       80 passed, 80 total
Snapshots:   0 total
Time:        5.886 s
Ran all test suites.

### Android Unit Tests & Debug APK (`cd android && ./gradlew testDebugUnitTest assembleDebug`) -> exit 0
> Task :react-native-safe-area-context:checkDebugAarMetadata UP-TO-DATE
> Task :react-native-safe-area-context:stripDebugDebugSymbols NO-SOURCE
> Task :react-native-safe-area-context:copyDebugJniLibsProjectAndLocalJars UP-TO-DATE
> Task :react-native-safe-area-context:extractDebugAnnotations UP-TO-DATE
> Task :react-native-safe-area-context:extractDeepLinksForAarDebug UP-TO-DATE
> Task :react-native-safe-area-context:mergeDebugGeneratedProguardFiles UP-TO-DATE
> Task :react-native-safe-area-context:mergeDebugConsumerProguardFiles UP-TO-DATE
> Task :react-native-safe-area-context:prepareDebugArtProfile UP-TO-DATE
> Task :react-native-safe-area-context:prepareLintJarForPublish UP-TO-DATE
> Task :react-native-safe-area-context:mergeDebugJavaResource UP-TO-DATE
> Task :react-native-safe-area-context:syncDebugLibJars UP-TO-DATE
> Task :react-native-safe-area-context:bundleDebugAar UP-TO-DATE
> Task :react-native-safe-area-context:assembleDebug UP-TO-DATE

[Incubating] Problems report is available at: file:///Users/admin/Documents/Projects/Shutterly/android/build/reports/problems/problems-report.html

Deprecated Gradle features were used in this build, making it incompatible with Gradle 10.

You can use '--warning-mode all' to show the individual deprecation warnings and determine if they come from your own scripts or plugins.

For more on this, please refer to https://docs.gradle.org/9.4.1/userguide/command_line_interface.html#sec:command_line_warnings in the Gradle documentation.

BUILD SUCCESSFUL in 2s
104 actionable tasks: 8 executed, 96 up-to-date
Consider enabling configuration cache to speed up this build: https://docs.gradle.org/9.4.1/userguide/configuration_cache_enabling.html
```

## Changed Files (73)
- `App.tsx`
- `GEMINI.md`
- `README.md`
- `android/app/src/main/java/com/shutterly/bridge/NativeCameraModule.kt`
- `android/app/src/main/java/com/shutterly/bridge/ShutterlyPackage.kt`
- `android/app/src/main/java/com/shutterly/camera/CameraSessionManager.kt`
- `android/app/src/main/java/com/shutterly/camera/GuidedFrameStream.kt`
- `android/app/src/main/java/com/shutterly/guided/GuidedAutoCapture.kt`
- `android/app/src/main/java/com/shutterly/guided/GuidedFrameAnalyzer.kt`
- `android/app/src/main/java/com/shutterly/guided/GuidedFrameGeometry.kt`
- `android/app/src/main/java/com/shutterly/guided/MediaPipeReferenceFeatureExtractor.kt`
- `android/app/src/main/java/com/shutterly/guided/ReferenceFeatureExtractor.kt`
- `android/app/src/main/java/com/shutterly/media/GuidedModels.kt`
- `android/app/src/main/java/com/shutterly/media/GuidedSessionJsonCodec.kt`
- `android/app/src/main/java/com/shutterly/media/GuidedSessionRepository.kt`
- `android/app/src/test/java/com/shutterly/bridge/NativeCameraModuleTest.kt`
- `android/app/src/test/java/com/shutterly/bridge/ShutterlyPackageTest.kt`
- `android/app/src/test/java/com/shutterly/camera/CameraSessionManagerTest.kt`
- `android/app/src/test/java/com/shutterly/guided/GuidedAutoCaptureControllerTest.kt`
- `android/app/src/test/java/com/shutterly/guided/GuidedFrameGeometryTest.kt`
- `android/app/src/test/java/com/shutterly/guided/GuidedGuidanceEngineTest.kt`
- `android/app/src/test/java/com/shutterly/guided/GuidedObservationComposerTest.kt`
- `android/app/src/test/java/com/shutterly/guided/GuidedPoseMatchingTest.kt`
- `android/app/src/test/java/com/shutterly/guided/GuidedReferenceAnalysisRunnerTest.kt`
- `android/app/src/test/java/com/shutterly/guided/GuidedReferenceAnalyzerTest.kt`
- `android/app/src/test/java/com/shutterly/media/GuidedSessionRepositoryTest.kt`
- `docs/DECISIONS.md`
- `docs/roadmap/03-guided-photography.md`
- `docs/roadmap/README.md`
- `src/native/index.ts`
- `src/shared/index.ts`
- `__tests__/AppNavigation.test.tsx`
- `android/app/src/main/java/com/shutterly/bridge/NativeGuidedModule.kt`
- `android/app/src/main/java/com/shutterly/bridge/guided/GuidedBridgeMapper.kt`
- `android/app/src/main/java/com/shutterly/bridge/guided/GuidedReferenceSourceOpener.kt`
- `android/app/src/main/java/com/shutterly/guided/GuidedReferencePreparationService.kt`
- `android/app/src/main/java/com/shutterly/guided/GuidedRuntimeSettings.kt`
- `android/app/src/main/java/com/shutterly/guided/GuidedSessionController.kt`
- `android/app/src/main/java/com/shutterly/guided/GuidedSessionCoordinator.kt`
- `android/app/src/test/java/com/shutterly/bridge/NativeGuidedModuleTest.kt`
- `android/app/src/test/java/com/shutterly/bridge/guided/GuidedBridgeMapperTest.kt`
- `android/app/src/test/java/com/shutterly/bridge/guided/GuidedReferenceSourceOpenerTest.kt`
- `android/app/src/test/java/com/shutterly/guided/GuidedReferencePreparationServiceTest.kt`
- `android/app/src/test/java/com/shutterly/guided/GuidedRuntimeSettingsTest.kt`
- `android/app/src/test/java/com/shutterly/guided/GuidedSessionCoordinatorTest.kt`
- `docs/AI_CODE_REVIEW.md`
- `scripts/ai-review-phase.sh`
- `src/features/guided/GuidedScreen.tsx`
- `src/features/guided/__tests__/GuidanceHud.test.tsx`
- `src/features/guided/__tests__/GuidedScreen.test.tsx`
- `src/features/guided/__tests__/OverlayControls.test.tsx`
- `src/features/guided/__tests__/ReferenceLibraryModal.test.tsx`
- `src/features/guided/__tests__/SessionCompareModal.test.tsx`
- `src/features/guided/__tests__/guidedGeometry.test.ts`
- `src/features/guided/__tests__/useGuidedController.test.tsx`
- `src/features/guided/components/GuidedPermissionView.tsx`
- `src/features/guided/components/GuidedTopBar.tsx`
- `src/features/guided/components/LiveGuidanceHud.tsx`
- `src/features/guided/components/OverlayControlsPanel.tsx`
- `src/features/guided/components/ReferenceLibraryModal.tsx`
- `src/features/guided/components/ReferenceOverlay.tsx`
- `src/features/guided/components/SessionCompareModal.tsx`
- `src/features/guided/guidanceCopy.ts`
- `src/features/guided/guidedGeometry.ts`
- `src/features/guided/index.ts`
- `src/features/guided/types.ts`
- `src/features/guided/useGuidedController.ts`
- `src/features/guided/useGuidedOverlay.ts`
- `src/native/__tests__/guided.test.ts`
- `src/native/guided.ts`
- `src/native/specs/NativeGuided.ts`
- `src/shared/navigation/appModes.ts`
- `src/shared/ui/AppModeSwitcher.tsx`

## Findings

### 1. `F-187d9eef0de0` [medium] (correctness, blocking=true, new) `src/features/guided/useGuidedController.ts:591-596`
- **Description:** Importing a reference during an active guided session updates JS activeReferenceId without switching the native session (or guarding on READY state), desynchronizing the overlay/HUD from the native CV engine.
- **Evidence:** In src/features/guided/useGuidedController.ts (performImport, lines 591-596), after importing and preparing a reference, the hook unconditionally executes `activeReferenceIdRef.current = imported.id; setActiveReferenceId(imported.id); setGuidance(null);` even when `sessionRef.current?.status === 'ACTIVE'` or `imported.analysisState !== 'READY'`. It never calls `selectActiveGuidedReference`, and `addGuidanceUpdatedListener` (lines 337-349) only filters by `event.sessionId` (not `event.referenceId`). Consequently, `ReferenceOverlay`, `GuidedTopBar`, and `ReferenceLibraryModal` (`isActive = reference.id === activeReferenceId`, rendering `ACTIVE` and `In Use` in lines 127, 168-176, 236) show the new or failed reference as active while `GuidedSessionCoordinator` continues scoring and tagging attempts against the previous reference.
- **Suggested correction:** When `sessionRef.current?.status === 'ACTIVE'` during `performImport`: if `imported.analysisState === 'READY'`, either invoke `selectActiveGuidedReference({ sessionId: currentSession.id, referenceId: imported.id })` and update `session`/`attempts`/`activeReferenceId` on success, or keep the current session's `activeReferenceId` unchanged so the user explicitly taps `Use Reference` to switch mid-session (and never switch `activeReferenceId` to a non-READY reference while a session is active). Also check `event.referenceId` in `addGuidanceUpdatedListener` against `activeReferenceIdRef.current` so stale-reference frames cannot update the HUD.

### 2. `F-fb6c88822a0f` [low] (edge_case, blocking=false, new) `src/features/guided/useGuidedController.ts:827-836`
- **Description:** Unmounting GuidedScreen while `startGuidedSession` is in flight leaks the newly started native guided session and frame stream.
- **Evidence:** In src/features/guided/useGuidedController.ts (lines 827-836), `startSession` awaits `startGuidedSession(...)` and checks `if (!isMountedRef.current) { return; }` without stopping `started.id`. Meanwhile, the unmount cleanup (lines 470-480) only stops a session if `sessionRef.current?.status === 'ACTIVE'` was already populated before unmount, so a mode switch mid-start leaves `GuidedSessionCoordinator.activeRuntime` active and `ImageAnalysis` attached in `CameraSessionManager`.
- **Suggested correction:** If `!isMountedRef.current` after `await startGuidedSession(...)` resolves, call `stopGuidedSession({ sessionId: started.id, completeSession: true }).catch(() => undefined)` before returning.

### 3. `F-885a9957c585` [low] (edge_case, blocking=false, new) `src/features/guided/components/SessionCompareModal.tsx:62-67`
- **Description:** Deleted per-attempt references in SessionCompareModal fall back to the unrelated active reference prop instead of showing a missing-reference placeholder.
- **Evidence:** In src/features/guided/components/SessionCompareModal.tsx (lines 62-67), `attemptReference` evaluates `(selectedAttempt?.referenceId ? references?.find(ref => ref.id === selectedAttempt.referenceId) : undefined) ?? reference`. If an attempt carries a `referenceId` that was subsequently deleted from `references`, `find` returns `undefined` and the nullish coalescing falls back to `reference` (displaying a different reference photo against that attempt).
- **Suggested correction:** Only fall back to `reference` when `selectedAttempt?.referenceId` is absent (or `references` is omitted); when `selectedAttempt.referenceId` is present and `references` is provided, return `undefined` if not found so the placeholder renders instead of a mismatched reference.
