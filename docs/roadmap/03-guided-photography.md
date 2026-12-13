# Milestone 3: Clicked-Inspired Guided Photography & Auto-Capture (`03-guided-photography.md`)

**Duration:** Weeks 9–12 | **Primary Device:** Samsung Galaxy S25 (`SM-S931B`) | **Priority:** High  
**Prerequisites:** [01-camera-mvp.md](./01-camera-mvp.md) (`done`), [02-pro-camera.md](./02-pro-camera.md) (`done`), [CAMERA_CAPABILITY_MATRIX.md](../CAMERA_CAPABILITY_MATRIX.md), [MODULE_BOUNDARIES.md](../MODULE_BOUNDARIES.md), [DECISIONS.md](../DECISIONS.md) (ADR-001, ADR-002, ADR-003)

## Objective
Implement Shutterly's core differentiator: helping users reproduce reference photographs with an offline native computer-vision guidance engine (`com.shutterly.guided`), reference & session persistence (`com.shutterly.media`), typed bridge contracts (`com.shutterly.bridge` / `src/native/`), and a React Native guided photography studio (`src/features/guided`) supporting translucent reference overlays (full-image and person-only), live alignment/pose cues, stability-gated auto-capture, and side-by-side session comparison.

## Contract & Scope
- **Allowed Paths:** `src/features/guided/`, `src/shared/`, `src/native/`, `App.tsx`, `__tests__/`, `android/app/src/`, `android/app/build.gradle`, `android/build.gradle`, `docs/`, `package.json`
- **Architecture & Boundary Guardrails:**
  - **Single Camera Session Owner:** Only `com.shutterly.camera` (`CameraSessionManager`) may open, configure, or close camera devices (`CameraManager`, `ProcessCameraProvider`). `com.shutterly.guided` consumes `ImageAnalysis` frames via a camera-provided hook/interface and triggers auto-capture through a direct Kotlin callback on `CameraSessionManager`.
  - **100% Offline, Native-Only Frame Path:** Reference feature extraction, MediaPipe Pose Landmarker, ML Kit Face Detection / Subject Segmentation, pose normalization, similarity scoring, temporal smoothing, and auto-capture latching stay strictly in Kotlin (`com.shutterly.guided`). Never send raw frames, bitmaps, or pixel buffers across the JS bridge—emit only compact throttled telemetry (`GuidanceSnapshot`, status, session events).
  - **Auto-Capture Reliability:** When stability/confidence thresholds latch, `com.shutterly.guided` triggers `CameraSessionManager` capture directly in Kotlin without waiting on a JS round-trip.
  - **Strict Feature Isolation:** `src/features/guided/` may import only `src/shared/*` and `src/native/*` (never `src/features/camera/*`, enforced by `.eslintrc.js`). Share camera/guided route wiring via `App.tsx` and `src/shared/`.
  - **Non-Destructive Media:** Imported reference images are copied/indexed into app-managed storage via `com.shutterly.media` without mutating user originals; captured attempts save non-destructively to `MediaStore.Images` (`Pictures/Shutterly`) linked to the active shooting session.
- **S25 Frame Budget & Compatibility Constraints:**
  - Keep live camera preview at `>= 30 FPS` and guided CV analysis at `15–30 FPS` on background executors using `ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST` (drop stale frames rather than queuing).
  - Support both rear (`cameraId=0`, `2`) and front (`cameraId=1`, `3`) cameras, accounting for sensor orientation and front-camera horizontal mirroring when computing normalized landmarks and directional cues.
  - Do not assume network access for model download at runtime; bundle required inference model assets in `android/app/src/main/assets/` (or bundled ML Kit models) so guided photography works completely offline.
- **Verification Gates (must pass and be ticked at the end of every phase before finishing):**
  - `npm run verify` (`tsc --noEmit`, `eslint .`, `jest --watchAll=false`)
  - `cd android && ./gradlew testDebugUnitTest` (plus `assembleDebug` whenever manifests, Gradle dependencies, bundled model assets, or `src/native/specs/` change)

---

## Execution Checklist

### Phase A — Reference Library, Session Models & Offline Reference Extraction (`com.shutterly.media`, `com.shutterly.guided`)
- [x] Define Room / DataStore models and `GuidedSessionRepository` in `com.shutterly.media` for reference photos (immutable app-managed copy, thumbnail URI, aspect ratio, user title/tags, cached pose/framing signature JSON, delete/rename) and multi-attempt shooting sessions (`sessionId`, linked reference IDs, captured attempt URIs, timestamps, match scores) — **DataStore JSON path chosen (ADR-004)**.
- [x] Implement offline reference photo analyzer in `com.shutterly.guided` to decode an imported reference image, extract normalized body landmarks / face bounds / optional person-only cutout mask (`PNG` with alpha in app storage), and persist the reference signature — **Phase A scope: `GuidedReferenceAnalyzer` + `ReferenceFeatureExtractor` contract + `PendingReferenceFeatureExtractor` stub; landmark/mask extraction lands in Phase B (ADR-005).**
- [x] Add JVM unit tests in `android/app/src/test/` for `GuidedSessionRepository`, reference CRUD/cleanup, session-attempt grouping, and signature serialization (`GuidedSessionRepositoryTest` 14, `FileGuidedReferenceStorageTest` 6, `GuidedReferenceAnalyzerTest` 4, `ReferenceImageExifTest` 3).
- [x] **Phase A Verify Gate:** Run `npm run verify` and `cd android && ./gradlew testDebugUnitTest` and record pass output in session summary — **Passed: JS 40/40 tests, lint + tsc clean; Android `BUILD SUCCESSFUL`, 140 tests / 28 suites, 0 failures.**

### Phase B — Offline CV Inference Engine: MediaPipe Pose, Face & Segmentation (`com.shutterly.guided`, `android/app/build.gradle`)
- [ ] Add pinned MediaPipe Tasks Vision (`tasks-vision`) and/or ML Kit Face Detection + Subject Segmentation dependencies in `android/build.gradle` / `android/app/build.gradle` and bundle offline model asset(s) under `android/app/src/main/assets/`
- [ ] Add a clean frame-stream hook on `CameraSessionManager` (`com.shutterly.camera`) so `com.shutterly.guided` attaches/detaches an `ImageAnalysis` analyzer (`STRATEGY_KEEP_ONLY_LATEST`, background executor, frame-budget throttling) only while Guided Mode is active
- [ ] Implement `GuidedFrameAnalyzer` in `com.shutterly.guided` running Pose Landmarker + face detection + optional person segmentation, normalizing coordinates for sensor rotation and front-camera mirroring
- [ ] Add JVM unit tests for rotation/mirroring landmark coordinate transforms, analyzer attach/detach lifecycle, and stale-frame backpressure handling
- [ ] **Phase B Verify Gate:** Run `npm run verify` and `cd android && ./gradlew testDebugUnitTest assembleDebug` (verifies Gradle deps + bundled assets)

### Phase C — Pose Normalization, Matching, Guidance Cues & Auto-Capture (`com.shutterly.guided`, `com.shutterly.camera`)
- [ ] Implement translation- and scale-invariant pose normalization (torso/hip-shoulder frame), keypoint similarity, joint-angle comparison, body orientation estimation, and subject framing/distance similarity scoring
- [ ] Implement temporal smoothing (EMA / confidence hysteresis) and actionable guidance generator producing compact `GuidanceSnapshot` cues (`overallScore`, `distanceCue`, `horizontalCue`, `verticalCue`, `poseCorrectionHint`, `countdownSeconds`, `autoCaptureState`)
- [ ] Implement stability-gated auto-capture state machine inside `com.shutterly.guided` (configurable confidence threshold + stability hold window, capture countdown, duplicate-capture cooldown/latch, manual capture override) wired directly to `CameraSessionManager` capture trigger
- [ ] Add JVM unit tests for pose normalization invariance, joint-angle math, temporal smoothing hysteresis, and auto-capture anti-jitter/cooldown guards
- [ ] **Phase C Verify Gate:** Run `npm run verify` and `cd android && ./gradlew testDebugUnitTest`

### Phase D — Native Guided Bridge & Overlay Contracts (`com.shutterly.bridge`, `src/native/`)
- [ ] Define `NativeGuided` TurboModule spec in `src/native/specs/NativeGuided.ts` (import/list/update/delete references, prepare reference cutout, start/stop guided session, select active reference, configure auto-capture & guidance sensitivity, trigger manual override, query session attempts) and throttled JSI events (`onGuidanceUpdated`, `onGuidedCaptureCompleted`, `onGuidedSessionUpdated`)
- [ ] Implement `NativeGuidedModule` in `com.shutterly.bridge` (thin validation + coroutine/thread marshaling to `com.shutterly.guided` and `com.shutterly.media`) and register in `ShutterlyPackage`
- [ ] Export typed JS wrappers and event subscriptions in `src/native/guided.ts` and `src/native/index.ts`, plus Jest tests for bridge payload mapping and unavailable-module handling
- [ ] **Phase D Verify Gate:** Run `npm run verify` and `cd android && ./gradlew testDebugUnitTest assembleDebug` (verifies `ShutterlySpecs` New Architecture codegen)

### Phase E — Guided Photography UI, Reference Overlay & Session Compare (`src/features/guided`, `src/shared`, `App.tsx`)
- [ ] Add top-level mode/screen navigation in `App.tsx` and `src/shared/` allowing seamless switching between Camera/Pro (`src/features/camera`) and Guided Photography (`src/features/guided`) without cross-feature imports
- [ ] Build Reference Library & Import drawer/modal in `src/features/guided/` (import from device gallery/picker, view reference thumbnails & pose-readiness status, rename/delete, switch references mid-session)
- [ ] Build translucent Reference Overlay view over `CameraPreviewContainer` supporting full-image and person-only cutout modes, adjustable opacity slider, pinch/drag scale, rotation, and X/Y offset reset, working across front and rear lenses
- [ ] Build Live Guidance HUD (alignment score ring/meter, distance/position/pose hints, auto-capture countdown indicator, auto-capture toggle + manual shutter override) and Session Gallery / Side-by-Side Comparison modal (swipe/split compare reference vs. captured attempts)
- [ ] Add Jest component and hook tests in `src/features/guided/__tests__/` covering reference management, overlay transform controls, guidance HUD states, and side-by-side comparison
- [ ] **Phase E Verify Gate:** Run `npm run verify` and `cd android && ./gradlew testDebugUnitTest`

### Phase F — S25 Hardware Endurance & Acceptance Verification
- [ ] Run full verification gates (`npm run verify` and `cd android && ./gradlew testDebugUnitTest assembleDebug`)
- [ ] Verify on Samsung Galaxy S25 (`SM-S931B`):
  - [ ] Import reference photos, generate thumbnails & person cutouts, and confirm original user photos are untouched
  - [ ] Guided overlay (full-image and person-only), opacity/scale/rotation/pan, and front/rear camera switching run smoothly
  - [ ] Live pose estimation & matching work in Airplane Mode (`>= 30 FPS` preview, responsive guidance cues)
  - [ ] Auto-capture triggers reliably once alignment stabilizes and does not spam duplicate captures under noisy motion; manual override always works
  - [ ] Multiple capture attempts group into a session and render cleanly in side-by-side comparison
- [ ] Update this spec's checklist/deviations, [CAMERA_CAPABILITY_MATRIX.md](../CAMERA_CAPABILITY_MATRIX.md) if any new constraints are found, and [roadmap/README.md](./README.md)

---

## Acceptance Criteria
1. Reference photographs can be imported, previewed (full-image or person-only), adjusted (opacity, scale, rotation, position), and deleted without mutating originals.
2. Live pose estimation, face detection, segmentation, and similarity scoring execute offline in Kotlin at `15–30 FPS` while preview stays `>= 30 FPS`.
3. Pose matching and temporal smoothing provide stable, actionable guidance across both rear and front cameras.
4. Auto-capture triggers cleanly when stability/confidence thresholds latch, prevents duplicate triggers, and keeps camera capture independent of JS frame processing.
5. Users can shoot multiple attempts against one or more references in a session and compare captures side-by-side.

## Deviations & Notes
- **Phase A (2026-12-13):** Chose DataStore JSON + app-managed files over Room/KSP (ADR-004) — zero Gradle churn, pure-JVM tests, bounded collections. `FileGuidedReferenceStorage` copies originals into `filesDir/guided/references/<id>/` and never mutates the source.
- **Phase A (2026-12-13):** Reference signature extraction is contract-first (ADR-005). `PendingReferenceFeatureExtractor` returns `UNSUPPORTED`; MediaPipe/ML Kit deps, model assets, landmark/face/mask extraction, and re-analysis of existing `PENDING`/`UNSUPPORTED` records belong to Phase B.
- **Phase A (2026-12-13):** Shared RFC-8259 JSON reader/writer extracted to `com.shutterly.media.MiniJson` (used by `ProPresetsStore` and `GuidedSessionJsonCodec`) to avoid a second hand-rolled parser; `ProPresetsStoreTest` guards the refactor.
- **Phase A (2026-12-13):** `GuidedReferenceAnalyzer` is pure classification; callers persist via `GuidedSessionRepository.updateReferenceAnalysis`, which enforces signature invariants (`READY` ⇔ non-null signature).
- **Phase A review follow-up (2026-12-13):** EXIF orientation now drives persisted dimensions — `ReferenceImageExif` is shared by `AndroidReferenceImageDecoder` (swaps width/height for 90°/270°/transpose/transverse) and the thumbnail writer (full orientation matrix, incl. mirrors). `GuidedSessionJsonCodec` degrades `READY` references with missing/empty signatures to `PENDING`, reference ids are validated as single path segments, and detaching a deleted reference bumps `session.updatedAtMs`.
- **Phase D wiring note:** `ImportGuidedReferenceRequest` takes a `File`, but the Android Photo Picker returns `content://` URIs. Phase D must add a `ContentResolver`/`InputStream` import path (staged copy) on `GuidedReferenceStorage`; originals must still never be mutated.
