# Milestone 1: Camera Engine & Core Camera Experience (`01-camera-mvp.md`)

**Duration:** Weeks 2–5 | **Primary Device:** Samsung Galaxy S25 (`SM-S931B`) | **Priority:** Critical  
**Prerequisites:** [00-foundation.md](./00-foundation.md) (`done`), [CAMERA_CAPABILITY_MATRIX.md](../CAMERA_CAPABILITY_MATRIX.md)

## Objective
Promote the Milestone 0 diagnostic prototype into a reliable, production-grade native camera engine (`com.shutterly.camera`), MediaStore/EXIF storage layer (`com.shutterly.media`), and full-screen React Native camera experience (`src/features/camera`) covering photo and video capture on the Samsung Galaxy S25.

## Contract & Scope
- **Allowed Paths:** `src/features/camera/`, `src/shared/`, `src/native/`, `App.tsx`, `__tests__/`, `android/app/src/`, `android/app/build.gradle`, `android/build.gradle`, `docs/`, `package.json`
- **Architecture & Boundary Guardrails:**
  - Only `com.shutterly.camera` (`CameraSessionManager`) may open, configure, or close camera devices (`CameraManager` / `ProcessCameraProvider`).
  - `com.shutterly.camera` communicates storage/persistence hooks to `com.shutterly.media` via interfaces; `com.shutterly.bridge` remains a thin TurboModule/Fabric adapter.
  - `src/features/camera` may import only `src/shared/*` and `src/native/*`.
  - Camera preview and shutter capture must stay functional independently of JS stalls.
- **S25 Hardware Constraints (from [CAMERA_CAPABILITY_MATRIX.md](../CAMERA_CAPABILITY_MATRIX.md)):**
  - Listed CameraX IDs are `0` (Back Logical `0.6×–10×`), `1` (Front), `2` (Back Ultrawide), `3` (Front Secondary). Physical `5` (Main Wide) and `6` (3× Tele) are sub-cameras of `0`, so default M1 rear lens presets (`0.6×`, `1×`, `3×`) drive `cameraId=0` zoom ratios (or explicit `cameraId=2` when targeting ultrawide).
  - Ultrawide (`2`) is fixed-focus (`minFocusDistance = 0.0 D`); focus-distance indicators/controls must degrade gracefully when fixed-focus is active.
  - Standard Camera2 exposure caps at `~150–267ms` and standard JPEG/RAW streams cap at `12.48 MP` (`4080×3060`); M1 targets `4080×3060` (`4:3`) and matching `16:9` / `1:1` crops/streams.
- **Verification Gates (run after every phase before finishing):**
  - `npm run verify` (`typecheck`, `lint`, `jest --watchAll=false`)
  - `cd android && ./gradlew testDebugUnitTest assembleDebug`

---

## Execution Checklist

### Phase A — Camera Engine Core, Capability Registry & Error Recovery (`com.shutterly.camera`)
- [x] Define `CameraSessionState` state machine (`Idle`, `Opening`, `Previewing`, `Capturing`, `Recording`, `Recovering`, `Error`) and thread-safe lifecycle ownership inside `CameraSessionManager`
- [x] Build runtime `CameraCapabilityRegistry` caching inspected lenses, zoom ratio ranges, presets (`0.6×`, `1×`, `3×` rear; `1×` front), flash/torch availability, EV range/step, and focus capability (`supportsAutoFocus` / `isFixedFocus`)
- [x] Implement foreground/background lifecycle recovery, CameraX/Camera2 `CameraState` error listeners, and clean unbind/rebind on rapid camera switches
- [x] Support `PreviewView.ImplementationMode.PERFORMANCE` for full-screen viewfinder (retaining `COMPATIBLE` option when clipped/transformed) and aspect-ratio/scale-type mapping
- [x] Add JVM unit tests for `CameraCapabilityRegistry`, `CameraSessionState` transitions, and error recovery

### Phase B — Camera Controls: Zoom, Tap-to-Focus, EV & Flash/Torch
- [x] Implement `setZoomRatio` / linear zoom control clamped to hardware `zoomRatioRange`
- [x] Implement tap-to-focus & metering (`FocusMeteringAction` via `PreviewView.meteringPointFactory`) with focus-state feedback and graceful no-op/fallback on fixed-focus lenses (`cameraId=2`)
- [x] Implement exposure compensation (`setExposureCompensationIndex` clamped to `CONTROL_AE_COMPENSATION_RANGE`) and flash/torch modes (`OFF`, `AUTO`, `ON`, `TORCH`)
- [x] Emit throttled native camera status/control events (`onCameraStateChanged`, `onFocusStateChanged`, `onZoomChanged`) across `NativeCamera` to `src/native/`
- [x] Add Kotlin and TypeScript unit tests for control clamping, bridge event/payload mapping, and `src/native/` wrappers

### Phase C — Photo Capture & MediaStore / EXIF Storage (`com.shutterly.media`)
- [x] Create `com.shutterly.media` repository interfaces & implementations (`MediaStoreMediaRepository`, `ExifMetadataPreserver`, thumbnail generator) so `camera/` saves captured media without leaking storage details
- [x] Upgrade JPEG capture in `CameraSessionManager` to support rotation, aspect ratio (`4:3`, `16:9`, `1:1`), flash mode, shutter feedback callback, and saving to `MediaStore.Images` (`Pictures/Shutterly`)
- [x] Preserve EXIF metadata (orientation, timestamp, focal length, aperture, ISO, exposure time, device tags) and generate a thumbnail URI/metadata payload for the camera HUD
- [x] Persist camera preferences (`DataStore`: active lens, aspect ratio, timer, flash mode, grid/level toggles)
- [x] Add unit tests for `MediaStoreMediaRepository` (mocked `ContentResolver`), EXIF tag preservation, and preferences store

### Phase D — Video Recording (`CameraX VideoCapture` + MediaStore)
- [x] Add `androidx.camera:camera-video` dependency and bind `Recorder` + `VideoCapture` alongside `Preview` in `CameraSessionManager` (with fallback handling if a lens/stream combination cannot bind `ImageCapture` + `VideoCapture` simultaneously)
- [x] Implement video recording lifecycle (`startRecording`, `pauseRecording`, `resumeRecording`, `stopRecording`) and `VideoRecordEvent` telemetry (recording state, elapsed duration ms, bytes written, finalized URI, errors)
- [x] Support `RECORD_AUDIO` permission with graceful silent-video fallback when microphone access is denied
- [x] Save MP4 recordings to `MediaStore.Video` (`Movies/Shutterly`) with video thumbnail extraction
- [x] Add Kotlin and TypeScript unit tests for recording state transitions, event mapping, and bridge calls

### Phase E — Primary Camera Screen & Core UI (`src/features/camera`, `src/shared`)
- [x] Add foundational design tokens & UI primitives in `src/shared/` (dark viewfinder palette, typography, pill/icon controls, rotation-aware icon wrapper)
- [x] Build full-screen camera screen in `src/features/camera/` using `CameraPreviewContainer` with pinch-to-zoom gesture, tap-to-focus reticle + inline EV slider, and `3×3` grid + horizon level overlay
- [x] Implement top utility bar (Flash/Torch, Timer `Off`/`3s`/`10s`, Aspect Ratio `4:3`/`16:9`/`1:1`, Grid/Level toggle, Diagnostics/Settings modal trigger)
- [x] Implement bottom capture dock (lens/zoom chips `0.6×` / `1×` / `3×`, Photo/Video mode toggle, shutter/record button with countdown & pause/resume UI, front/rear flip button, latest-capture thumbnail preview)
- [x] Implement Android runtime permission flow (`CAMERA`, `RECORD_AUDIO` when entering Video) with explicit capability/permission-denied fallback UI
- [x] Wire `App.tsx` to launch the primary camera experience (keeping M0 Diagnostics reachable from the top bar) and add Jest UI/hook tests

### Phase F — S25 Hardware Endurance & Acceptance Verification
- [x] Run full verification gates (`npm run verify` and `cd android && ./gradlew testDebugUnitTest assembleDebug`)
- [x] Verify on Samsung Galaxy S25 (`SM-S931B`):
  - [x] Front/rear switching and `0.6×` / `1×` / `3×` lens switching ×20 rapid cycles with zero crashes or leaks
  - [x] Tap-to-focus, EV slider, zoom, and flash/torch on back wide (`0`) and graceful degradation on ultrawide (`2`)
  - [x] Photo JPEG capture saved to `Pictures/Shutterly` with valid EXIF and thumbnail update
  - [x] Video MP4 start/pause/resume/stop saved to `Movies/Shutterly` and verified playable
  - [x] Foreground/background recovery across app switch and screen lock/unlock
- [x] Document any deviations or newly discovered S25 constraints in [CAMERA_CAPABILITY_MATRIX.md](../CAMERA_CAPABILITY_MATRIX.md) and update this spec

---

## Acceptance Criteria
1. Front and rear cameras switch reliably without crashes, leaks, or stuck preview surfaces across repeated cycles.
2. Supported rear lenses/zoom presets (`0.6×`, `1×`, `3×`), pinch/slider zoom, tap-to-focus, EV, flash/torch, timer, grid/level, and aspect ratio controls operate accurately on the S25.
3. Captured JPEG photos save to `MediaStore` (`Pictures/Shutterly`) with intact EXIF metadata and immediate thumbnail preview.
4. Recorded MP4 videos (including pause/resume) save to `MediaStore` (`Movies/Shutterly`) and play back cleanly.
5. Camera recovers cleanly from foreground/background transitions and permission/hardware errors.

## Deviations & Notes
- **Phase A (`CameraPreviewContainerNativeComponent.ts`):** `aspectRatio` is typed as `string` in the Fabric Codegen native spec (`CameraPreviewContainerNativeComponent.ts`) while keeping the strict union `'full' | '4:3' | '16:9' | '1:1'` on `CameraPreviewContainer.tsx` and `PreviewLayoutMapper.kt`, because React Native C++ Codegen emits enum identifiers directly from string union literals (making `4:3` / `16:9` / `1:1` invalid C++ identifiers). The M0 diagnostic card in `App.tsx` retains `implementationMode="compatible"` for `borderRadius` clipping, while `CameraPreviewContainer` defaults to `performance`.
- **Phase B (`NativeCamera.ts`, `ShutterlyCameraPreviewView.kt`):** Tap-to-focus accepts normalized `[0..1]` preview coordinates across `NativeCamera.focusAtPoint` and converts them to `PreviewView.meteringPointFactory` coordinates inside `ShutterlyCameraPreviewView` (falling back to `SurfaceOrientedMeteringPointFactory(1f, 1f)` when no preview view is attached). Bridge events (`onCameraStateChanged`, `onFocusStateChanged`, `onZoomChanged`) use React Native 0.89 `CodegenTypes.EventEmitter<T>` and a 50ms leading+trailing `EventThrottler`. String fields such as flash mode and focus/session states use `string` in `NativeCamera.ts` for Codegen safety and strict union types in `src/native/camera.ts`.
- **Phase C (`com.shutterly.media`, `CameraSessionManager.kt`, `NativeCamera.ts`):** CameraX `ResolutionSelector` supports `4:3` and `16:9` natively, so `1:1` captures on the `4:3` sensor stream and center-crops via `AndroidJpegAspectCropper` with EXIF tags copied onto the cropped output (`ExifMetadataPreserver`). `MediaStoreMediaRepository` and `NativeCameraModule` defer `ContentResolver`, `MediaStore.Images.Media.EXTERNAL_CONTENT_URI`, and `DataStore` access off constructors so relaxed-mock JVM tests work cleanly alongside `ExifDocumentFactory` (`androidx.exifinterface.media.ExifInterface` uses `android.util.Pair` stubs under JVM unit tests). `NativeCamera` exposes `setAspectRatio`, `capturePhoto`, `getCameraPreferences`, `updateCameraPreferences`, and `onShutter` (using `string` for enum-like fields in `NativeCamera.ts` for Codegen safety and strict unions in `src/native/camera.ts`), plus `clearActiveCameraId` in `CameraPreferencesPatchPayload` to clear a pinned lens back to default.
- **Phase D (`CameraSessionBackend.kt`, `CameraSessionManager.kt`, `MediaStoreMediaRepository.kt`, `NativeCamera.ts`):** `Recorder` writes staged MP4 files via `FileOutputOptions` and delegates final `MediaStore.Video` (`Movies/Shutterly`) persistence and `MediaMetadataRetriever` frame thumbnail extraction to `MediaStoreMediaRepository.saveRecordedVideo`, preserving the `camera/` → `media/` module boundary and enabling deterministic JVM `ContentResolver` unit tests. `AndroidCameraXSessionBackend` attempts simultaneous `Preview + ImageCapture + VideoCapture` binding and falls back cleanly via `bindWithStreamFallback` (`Preview + ImageCapture` by default, auto-rebinding to `Preview + VideoCapture` on `startRecording` and back on `capturePhoto` when simultaneous binding is unsupported). `NativeCamera` adds `startRecording`, `pauseRecording`, `resumeRecording`, `stopRecording`, `getRecordingStatus`, `onVideoRecordingEvent`, and optional `hasBoundVideoCapture` on preview/session payloads (`string` enum fields in `NativeCamera.ts`, strict union types in `src/native/camera.ts`).
- **Phase E (`src/shared/`, `src/features/camera/`, `DeviceOrientationMonitor.kt`, `AndroidManifest.xml`, `App.tsx`):** `MainActivity` is portrait-locked (`android:screenOrientation="portrait"`) while `DeviceOrientationMonitor` (`Sensor.TYPE_GRAVITY` with `TYPE_ACCELEROMETER` fallback, 50ms throttle) emits `onDeviceOrientationChanged` across `NativeCamera` so `RotationAwareIcon`, the horizon level overlay, and `rotationDegrees` on `capturePhoto`/`startVideoRecording` operate smoothly without Activity relayout jumps. Pinch-to-zoom, tap-to-focus, and the inline EV slider use built-in React Native `PanResponder` and geometric View icons (zero external gesture/SVG/sensor dependencies). The top utility bar exposes direct 1-tap `Grid` and `Level` toggles alongside Flash/Torch, Timer, Aspect Ratio (`4:3`/`16:9`/`1:1`), and the Settings & M0 Diagnostics modal (`DiagnosticsSettingsModal`).
- **Phase F (`ViewfinderOverlays.tsx`, S25 Hardware Verification):** Live S25 testing caught an inline EV slider touch-target bug where touching the inner `evThumb` shifted `evt.nativeEvent.locationX` relative to the thumb instead of the `132dp` track; resolved by setting `pointerEvents="none"` on `evTrack`, tracking `grantLocalX + gestureState.dx`, and disabling termination requests while dragging. On S25 `cameraId=0`, simultaneous `Preview + ImageCapture + VideoCapture(Quality.UHD)` binding resolves `4:3` stills to `1920×1440` (`1:1` crop `1440×1440`) and `16:9` stills to `3840×2160` (`4080×3060` remains available when `VideoCapture` is not bound, deferred to M2 Pro/RAW still mode). Ultrawide fixed-focus verification on device exercised the `0.6×` preset on logical `0` routing to sub-camera `2` (`FF` indicator + `AE • FIXED` reticle badge).
