# AI Phase Review: Phase C — Pose Normalization, Matching, Guidance Cues & Auto-Capture (`com.shutterly.guided`, `com.shutterly.camera`) (Round 1/2)

- **Timestamp:** 2026-12-14T19:41:35.850Z
- **Spec:** `docs/roadmap/03-guided-photography.md`
- **Git Baseline:** `712720c~1..712720c` (HEAD `712720c`)
- **Reviewer:** `gemini-4-hydrogen-high` (effort `high`, read-only `--mode plan`)
- **Phase Status:** **changes_required** (model raw status=`changes_required`, verification_passed=true)
- **Counts:** critical=0, high=1, medium=2, low=1, informational=0, blocking=3
- **Findings State:** `docs/reviews/03-guided-photography-phase-c-findings.json`
- **Conversation ID:** `527cde84-8b56-4004-b5a4-9cf3a1c31e37`

## Summary
Read-only specification review of M3 Phase C (commit 712720c~1..712720c) found 1 high and 2 blocking medium correctness/concurrency defects (plus 1 non-blocking low edge-case finding), requiring changes before Phase C approval.

## Spec Compliance
Phase C implements torso-local pose normalization, Gaussian keypoint similarity, 8-joint angle comparison, body orientation estimation, framing comparison, EMA smoothing with directional cue hysteresis, and the stability-gated AutoCaptureStateMachine wired directly to CameraSessionManager.capturePhoto via GuidedAutoCaptureController. However, three blocking defects affect spec compliance and reliability: (1) front-camera horizontal mirroring in GuidedCoordinateMath.transformLandmarks fails to swap left/right anatomical landmark indices, breaking front-camera pose matching and directional pose hints required by the S25 compatibility constraints and Acceptance Criterion 3; (2) CameraSessionManager and GuidedAutoCaptureController mix System.nanoTime() and SystemClock.elapsedRealtime() timestamps for frame vs. manual cooldown tracking; and (3) GuidedAutoCaptureController lacks synchronization across analyzer/caller threads and mutates cooldown/lastSnapshot even when a capture is already in flight. Module boundaries (com.shutterly.camera independent of com.shutterly.guided; single CameraSessionManager owner; zero raw pixels over bridge) are respected.

## Verification Assessment
Deterministic verification (`cd android && ./gradlew testDebugUnitTest assembleDebug`) exited 0 (BUILD SUCCESSFUL, 104 tasks). However, unit tests in 712720c did not exercise mirrored front-camera full-pose matching against an unmirrored reference, mixed clock domains across CameraSessionManager and GuidedAutoCaptureController, or rejected manual capture during an in-flight capture.

## Deterministic Verification Output
```text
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

## Changed Files (35)
- `README.md`
- `android/app/build.gradle`
- `android/app/src/main/assets/models/README.md`
- `android/app/src/main/assets/models/pose_landmarker_lite.task`
- `android/app/src/main/java/com/shutterly/camera/CameraSessionManager.kt`
- `android/app/src/main/java/com/shutterly/camera/GuidedFrameStream.kt`
- `android/app/src/main/java/com/shutterly/guided/GuidedAutoCapture.kt`
- `android/app/src/main/java/com/shutterly/guided/GuidedFaceDetector.kt`
- `android/app/src/main/java/com/shutterly/guided/GuidedFrameAnalyzer.kt`
- `android/app/src/main/java/com/shutterly/guided/GuidedFrameGeometry.kt`
- `android/app/src/main/java/com/shutterly/guided/GuidedGuidance.kt`
- `android/app/src/main/java/com/shutterly/guided/GuidedObservationComposer.kt`
- `android/app/src/main/java/com/shutterly/guided/GuidedPersonMask.kt`
- `android/app/src/main/java/com/shutterly/guided/GuidedPoseEngine.kt`
- `android/app/src/main/java/com/shutterly/guided/GuidedPoseMatching.kt`
- `android/app/src/main/java/com/shutterly/guided/GuidedReferenceAnalysisRunner.kt`
- `android/app/src/main/java/com/shutterly/guided/MediaPipeReferenceFeatureExtractor.kt`
- `android/app/src/main/java/com/shutterly/guided/ReferenceFeatureExtractor.kt`
- `android/app/src/main/java/com/shutterly/media/GuidedReferenceStorage.kt`
- `android/app/src/main/java/com/shutterly/media/ReferenceImageExif.kt`
- `android/app/src/test/java/com/shutterly/camera/CameraSessionManagerTest.kt`
- `android/app/src/test/java/com/shutterly/camera/FrameStreamBudgetTest.kt`
- `android/app/src/test/java/com/shutterly/guided/GuidedAutoCaptureControllerTest.kt`
- `android/app/src/test/java/com/shutterly/guided/GuidedAutoCaptureStateMachineTest.kt`
- `android/app/src/test/java/com/shutterly/guided/GuidedFrameGeometryTest.kt`
- `android/app/src/test/java/com/shutterly/guided/GuidedGuidanceEngineTest.kt`
- `android/app/src/test/java/com/shutterly/guided/GuidedObservationComposerTest.kt`
- `android/app/src/test/java/com/shutterly/guided/GuidedPoseMatchingTest.kt`
- `android/app/src/test/java/com/shutterly/guided/GuidedReferenceAnalysisRunnerTest.kt`
- `android/app/src/test/java/com/shutterly/guided/GuidedTestFixtures.kt`
- `android/app/src/test/java/com/shutterly/guided/PersonMaskSummaryTest.kt`
- `android/build.gradle`
- `docs/DECISIONS.md`
- `docs/roadmap/03-guided-photography.md`
- `docs/roadmap/README.md`

## Findings

### 1. `F-cf0e752664c0` [high] (correctness, blocking=true, new) `android/app/src/main/java/com/shutterly/guided/GuidedFrameGeometry.kt:64-71`
- **Description:** Front-camera horizontal mirroring flips x without swapping BlazePose left/right anatomical landmark indices, breaking pose matching on front-facing cameras.
- **Evidence:** In GuidedFrameGeometry.kt (lines 64-71), transformLandmarks maps each landmark's (x, y) via transformPoint (displayX = 1f - rotatedX when mirrored=true) without swapping left/right anatomical indices (e.g. LEFT_SHOULDER/RIGHT_SHOULDER, LEFT_ELBOW/RIGHT_ELBOW, LEFT_WRIST/RIGHT_WRIST, LEFT_HIP/RIGHT_HIP, LEFT_KNEE/RIGHT_KNEE, LEFT_ANKLE/RIGHT_ANKLE). In GuidedPoseMath.normalize (GuidedPoseMatching.kt line 230) and keypointSimilarity (line 385), the torso basis defines rightX = -upY and rightY = upX; mirroring x without swapping left/right indices moves e.g. LEFT_WRIST to the opposite side of the torso relative to an unmirrored reference signature, collapsing keypointScore and producing inverted jointAngleDeviations and correctionHint cues.
- **Suggested correction:** When orientation.mirrored is true and landmarks form a full 33-point BlazePose list (or contain paired indices), swap BlazePose left/right landmark pairs after horizontal mirroring so visually aligned front-camera poses match unmirrored reference signatures and emit accurate left/right hints. Add a front-camera mirrored pose-matching test in GuidedPoseMatchingTest.

### 2. `F-8fe31cbaf1e8` [medium] (correctness, blocking=true, new) `android/app/src/main/java/com/shutterly/guided/GuidedAutoCapture.kt:273-305`
- **Description:** Clock-domain mismatch between CameraSessionManager frame timestamps (System.nanoTime) and GuidedAutoCaptureController manual capture timestamps (SystemClock.elapsedRealtime) corrupts auto-capture cooldown duration.
- **Evidence:** CameraSessionManager.kt defaults clockMs to { System.nanoTime() / 1_000_000L } (line 106) and stamps CameraAnalysisFrame.frameTimestampMs = clockMs() (line 3431). GuidedAutoCaptureController.handleObservation (GuidedAutoCapture.kt lines 282-283) advances guidanceEngine using observation.frameTimestampMs, whereas GuidedAutoCaptureController defaults clockMs to { SystemClock.elapsedRealtime() } (line 273) and uses it in triggerManualCapture (line 301) to set AutoCaptureStateMachine.cooldownUntilMs = nowMs + config.cooldownMs. Because System.nanoTime() pauses during device deep sleep while SystemClock.elapsedRealtime() continues advancing (and the two clocks differ in epoch), manual capture cooldown either remains latched for the sleep delta plus cooldownMs or expires immediately on the next frame.
- **Suggested correction:** Use a single monotonic clock across CameraSessionManager, FrameStreamBudget, GuidedFrameAnalyzer, and GuidedAutoCaptureController (e.g. SystemClock.elapsedRealtime() in both CameraSessionManager and GuidedAutoCaptureController).

### 3. `F-cd55404e20af` [medium] (correctness, blocking=true, new) `android/app/src/main/java/com/shutterly/guided/GuidedAutoCapture.kt:282-326`
- **Description:** GuidedAutoCaptureController lacks synchronization across analyzer and caller threads and mutates cooldown and lastSnapshot before verifying captureInFlight.
- **Evidence:** In GuidedAutoCapture.kt, handleObservation (lines 282-294, invoked from the camera analyzer executor), triggerManualCapture (lines 301-316), and reset (lines 319-322) call mutable unsynchronized state in GuidedGuidanceEngine and AutoCaptureStateMachine without mutual exclusion, creating a data race on smoothed values, stableSinceMs, countdownStartedAtMs, and cooldownUntilMs. Additionally, triggerManualCapture invokes guidanceEngine.notifyManualCapture(nowMs) and overwrites lastSnapshot (lines 302-310) before launchCapture checks captureInFlight.compareAndSet(false, true) (line 325), so a rejected manual capture during an in-flight capture still mutates cooldown and lastSnapshot.
- **Suggested correction:** Serialize handleObservation, triggerManualCapture, and reset under a common lock, and reserve captureInFlight before calling guidanceEngine.notifyManualCapture(nowMs) or updating lastSnapshot in triggerManualCapture. Add a unit test verifying rejected manual captures leave cooldown and lastSnapshot unchanged.

### 4. `F-1fbaa69f9775` [low] (edge_case, blocking=false, new) `android/app/src/main/java/com/shutterly/guided/GuidedFrameGeometry.kt:109-114`
- **Description:** GuidedCoordinateMath.confidenceOf averages visibility across all 33 BlazePose landmarks, which can drop waist-up portraits below minPoseConfidence.
- **Evidence:** GuidedCoordinateMath.confidenceOf (GuidedFrameGeometry.kt lines 109-114) averages visibility across all landmarks in the list. In waist-up framing, lower-body and finger landmarks (17..22, 25..32) have near-zero visibility, pulling the 33-landmark mean below GuidedGuidanceConfig.minPoseConfidence (0.45f) even when core upper-body landmarks are highly visible.
- **Suggested correction:** For 33-point BlazePose outputs, compute pose confidence over core visible/upper-body landmarks (e.g., nose, shoulders, elbows, hips) while retaining full-list averaging for shorter synthetic test landmark lists.
