# Architectural Decision Records (ADRs)

Record major technical choices here when made or revised. Keep entries short: Context, Decision, Consequences.

---

## ADR-001: React Native New Architecture + Native Kotlin Engines
- **Status:** Accepted (Milestone 0 baseline)
- **Context:** Shutterly requires a flagship-grade UI alongside low-latency camera control, 15–30 FPS offline CV (MediaPipe/ML Kit), and OpenGL ES editing. Running frame loops or image math over a legacy JS bridge causes frame drops and shutter lag.
- **Decision:** Use React Native (`0.89.0`, `newArchEnabled=true`) with **TurboModules/JSI** and **Fabric Native Components** for the UI/native boundary, while keeping all camera lifecycle, CV inference, GPU rendering, and persistence in Kotlin (`com.shutterly.*`).
- **Consequences:** Native preview and auto-capture continue functioning even if JS stalls; `src/native/` and `com.shutterly.bridge` remain strict, typed thin adapters.

## ADR-002: Hybrid CameraX + Camera2 Ownership via `CameraSessionManager`
- **Status:** Accepted (Milestone 0 baseline)
- **Context:** CameraX simplifies lifecycle, preview, and video capture, while Camera2 (`camera2.interop`) is needed for fine-grained Samsung Galaxy S25 capabilities (physical lens IDs, manual ISO/shutter/focus, RAW/DNG streams, capability probing).
- **Decision:** Centralize all camera access inside `com.shutterly.camera.CameraSessionManager`, starting with CameraX and selectively layering Camera2 interop/capture paths where CameraX lacks coverage.
- **Consequences:** No other module may touch `CameraManager` or `ProcessCameraProvider`; all hardware capabilities are probed at runtime and recorded in a capability registry.

## ADR-003: Feature-Sliced JS Structure & Disk-Backed Spec Workflow
- **Status:** Accepted (Milestone 0 baseline)
- **Context:** Long multi-domain sessions degrade context efficiency and risk cross-module coupling.
- **Decision:** Organize `src/` by business feature (`src/features/*`) and track each milestone/sub-task as checklist specs in `docs/roadmap/`, verified by deterministic checks (`tsc`, `eslint`, `jest`, Gradle tests).
- **Consequences:** Tasks stay bounded to 1 task = 1 session with clean `/clear` boundaries between completed checklist items.

## ADR-004: DataStore JSON for Guided References & Sessions (no Room in M3)
- **Status:** Accepted (Milestone 3, Phase A)
- **Context:** `com.shutterly.media` already persists preferences and Pro presets as DataStore JSON (`ProPresetsStore`, `CameraPreferencesStore`) with a pure-Kotlin codec and an injected `DataStore`, so JVM tests run without Robolectric. Guided references/sessions are bounded collections (tens of records) with no joins or ad-hoc queries; media bytes stay on disk via app-managed files. Room would add Room + KSP artifacts that must match Kotlin `2.3.21`, plus an `assembleDebug` gate, for no query benefit.
- **Decision:** Persist guided reference metadata and shooting sessions as schema-versioned JSON documents inside a single DataStore (`shutterly_guided_sessions`), while `GuidedReferenceStorage` owns the immutable reference copies/thumbnails under `filesDir/guided/references/<id>/`. Keep the `GuidedSessionRepository` interface storage-agnostic.
- **Consequences:** Phase A stays pure-JVM testable with zero Gradle churn; the repository can be re-backed by Room later without touching callers. If M4 gallery work needs relational queries, introduce Room there behind its own interface rather than retrofitting this store.
- **Supersedes:** none.

## ADR-005: Contract-First Reference Analysis (CV backend deferred to Phase B)
- **Status:** Accepted (Milestone 3, Phase A)
- **Context:** The spec's Phase A asks for reference signature extraction, but MediaPipe/ML Kit dependencies and bundled model assets belong to Phase B. Pulling them into Phase A would break the "no Gradle churn before the inference phase" boundary and force `assembleDebug` into a persistence-only task.
- **Decision:** Phase A delivers the persistence contract plus `ReferenceFeatureExtractor` (in `com.shutterly.guided`), a `PendingReferenceFeatureExtractor` that reports `UNSUPPORTED`, and `GuidedReferenceAnalyzer`, which classifies decode/extract outcomes into `ReferenceAnalysisState`. Phase B swaps in the MediaPipe/ML Kit extractor without changing the repository or the persisted schema.
- **Consequences:** References are importable now and remain re-analyzable; `UNSUPPORTED`/`PENDING` records must be re-run after Phase B lands. No placeholder is allowed to emit fake landmarks.

## ADR-006: On-Device MediaPipe Pose + Pose-Derived Person Mask (M3 Phase B)
- **Status:** Accepted (Milestone 3, Phase B)
- **Context:** Guided Mode needs pose landmarks, face bounds, and person-only cutouts offline at 15–30 FPS while preview stays ≥ 30 FPS. Options were MediaPipe Tasks Vision + a second segmentation task, ML Kit Subject Segmentation, or deriving the person mask from the pose task. ML Kit's bundled subject-segmentation artifact is not published under `com.google.mlkit`, and a second model adds download size and a second inference pass per frame.
- **Decision:** Pin `com.google.mediapipe:tasks-vision:0.10.35` and bundle `pose_landmarker_lite.task`; enable `setOutputSegmentationMasks` only when a mask is needed (reference extraction, optional live overlay). Use bundled `com.google.mlkit:face-detection:16.1.7` for face bounds. Feed the landmarker an upright bitmap in synchronous `VIDEO` mode from the existing single camera analyzer executor, mirror normalized coordinates for front lenses, and gate frames with `FrameStreamBudget` (target FPS + single in-flight) on top of `STRATEGY_KEEP_ONLY_LATEST`. Reference masks are written as `person_mask.png` in the immutable managed reference directory.
- **Consequences:** One 5.7 MB model asset and zero runtime downloads; pose, face, and mask results share one frame and one coordinate space. Synchronous inference intentionally couples analysis latency to the frame budget (stale frames drop instead of queueing) and never blocks preview or shutter. MediaPipe adds ~6–14 MB of JNI per ABI, so release ABI splits are a Phase F follow-up. GPU delegation is configurable but CPU is the default for deterministic S25 behavior.
- **Supersedes:** none (extends ADR-005).

## ADR-007: Pure-JVM Guided Matching, Guidance & Auto-Capture With Native Capture Trigger (M3 Phase C)
- **Status:** Accepted (Milestone 3, Phase C)
- **Context:** Pose matching, temporal stabilization, and stability-gated auto-capture must run offline inside the camera analysis loop, stay deterministic/JVM-testable without MediaPipe natives, and trigger capture without waiting on the JS bridge.
- **Decision:** Keep matching/guidance/auto-capture as pure Kotlin in `com.shutterly.guided` (`GuidedPoseMatching`, `GuidedGuidance`, `GuidedAutoCapture`) using torso-frame normalized landmarks, EMA smoothing, cue/capture hysteresis, and an explicit state machine. `GuidedAutoCaptureController` launches `CameraSessionManager.capturePhoto` on a native `CoroutineScope` through `CameraSessionManagerCaptureTrigger` (or `forCameraSession`), with manual override sharing the cooldown latch; only compact `GuidanceSnapshot`/`GuidedCaptureOutcome` events leave the engine.
- **Consequences:** Phase D only maps compact bridge payloads/config and wires engine/controller lifecycles; `com.shutterly.guided` depends on `com.shutterly.camera` (allowed direction), while `camera/` remains free of guided logic. New references require a new engine or `reset()`, and no raw pixels or frames cross JS.
- **Supersedes:** none.

---

## ADR-008: Native Guided Session Coordinator + Stream Import Behind a Thin Bridge (M3 Phase D)
- **Status:** Accepted (Milestone 3, Phase D)
- **Context:** The `NativeGuided` TurboModule must expose reference CRUD/preparation, session lifecycle, auto-capture/guidance configuration, manual override, and throttled events without putting CV/session logic in `bridge/` or sending pixels to JS. The Android Photo Picker also hands back `content://` URIs rather than files.
- **Decision:** Add `GuidedSessionCoordinator` and `GuidedReferencePreparationService` in `com.shutterly.guided`; `NativeGuidedModule` only validates maps, marshals coroutines, opens reference source streams (`GuidedReferenceSourceOpener` for `content://`/`file:`), and maps compact payloads via `GuidedBridgeMapper`. The coordinator requires a `READY` reference, attaches `GuidedFrameAnalyzer` through `CameraSessionManager.startGuidedFrameStream`, rebuilds the engine/controller on reference/config changes, records completed captures as session attempts, and emits throttled guidance + capture + session events. Reference stream imports stage bytes in cache storage before delegating to the immutable `GuidedReferenceStorage` copy.
- **Consequences:** Domain logic stays testable on the JVM in `guided/` and `media/`; `bridge/` remains a thin adapter registered in `ShutterlyPackage`. All client payloads are typed and normalized in `src/native/guided.ts`, with explicit `NativeBridgeUnavailableError` handling when the module is absent. Changing settings or active reference resets guidance smoothing/auto-capture latches (intentional). Phase E consumes these wrappers for the Guided Photography UI.
- **Supersedes:** none (extends ADR-004, ADR-006, ADR-007).

---

## ADR-009: Guided Studio UI + Native Document Picker on the Thin Bridge (M3 Phase E)
- **Status:** Accepted (Milestone 3, Phase E)
- **Context:** The Guided Studio needs to pick gallery photos, render a translucent reference overlay over the camera preview, show live pose guidance, and compare attempts without importing camera internals into `src/features/guided/` or passing frames through JS.
- **Decision:** Keep top-level mode switching in `App.tsx` via shared `AppMode`/`AppModeSwitcher`; keep all overlay transform math in pure `guidedGeometry.ts`; read compact native events through `src/native/guided.ts`; and add `NativeGuided.pickReferenceImage` (Android `ACTION_OPEN_DOCUMENT` via `ActivityEventListener`) so the picker returns only a content URI string to JS. Reference imports still stage/copy through the immutable repository path.
- **Consequences:** `src/features/guided` imports only `src/shared` and `src/native`, never `src/features/camera`; media bytes remain native-only. Adding the picker method changes `NativeGuidedSpec` codegen, so spec-native changes require `assembleDebug` in addition to unit tests. Cancellation resolves an empty string and invalidation rejects pending picker promises.
- **Supersedes:** none (extends ADR-001, ADR-008).
