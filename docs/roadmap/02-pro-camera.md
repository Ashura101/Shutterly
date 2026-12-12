# Milestone 2: Pro Controls, RAW/DNG & Advanced Video (`02-pro-camera.md`)

**Duration:** Weeks 6–8 | **Primary Device:** Samsung Galaxy S25 (`SM-S931B`) | **Priority:** High  
**Prerequisites:** [01-camera-mvp.md](./01-camera-mvp.md) (`done`), [CAMERA_CAPABILITY_MATRIX.md](../CAMERA_CAPABILITY_MATRIX.md), [DECISIONS.md](../DECISIONS.md) (ADR-002)

## Objective
Extend the Milestone 1 camera engine (`com.shutterly.camera`), storage layer (`com.shutterly.media`), and React Native camera UI (`src/features/camera`) into a capability-driven **Pro Photography & Advanced Video** suite: manual sensor/optical controls (ISO, shutter speed, manual focus, white balance, AF/AE lock), full-resolution `RAW/DNG`, `JPEG+RAW`, `HEIF`, and burst capture, real-time native monitoring tools (histogram, focus peaking, zebra warnings), custom shooting presets, metadata inspection, and configurable high-spec video recording.

## Contract & Scope
- **Allowed Paths:** `src/features/camera/`, `src/shared/`, `src/native/`, `App.tsx`, `__tests__/`, `android/app/src/`, `android/app/build.gradle`, `docs/`, `package.json`
- **Architecture & Boundary Guardrails:**
  - Only `com.shutterly.camera` (`CameraSessionManager`) may open, configure, or close camera devices (`CameraManager`, `ProcessCameraProvider`, or Camera2 capture sessions).
  - Follow ADR-002: keep CameraX as the primary session backbone and use `androidx.camera.camera2.interop` (or a Camera2 capture path owned inside `CameraSessionManager`) for manual sensor requests, `RAW_SENSOR` / `DngCreator` capture, and fine-grained video/OIS settings.
  - **Zero raw frames over the JS bridge:** `ImageAnalysis` streams for histogram, focus peaking, and zebra exposure warnings run strictly in Kotlin (`com.shutterly.camera` / native preview overlay inside `com.shutterly.bridge.preview`). Only compact throttled telemetry (histogram bins, live ISO/shutter/focus readout, capture metadata) crosses `NativeCamera` to JS.
  - `src/features/camera` may import only `src/shared/*` and `src/native/*`.
  - Never overwrite original captured files; `JPEG+RAW` pairs and burst sequences are stored non-destructively in `MediaStore` via `com.shutterly.media`.
- **S25 Hardware Constraints (from [CAMERA_CAPABILITY_MATRIX.md](../CAMERA_CAPABILITY_MATRIX.md)):**
  - **Full-Res Still & RAW Mode (`4080×3060`, `12.48 MP`):** In M1, simultaneous `Preview + ImageCapture + VideoCapture(UHD)` on `cameraId=0` caps `4:3` stills at `1920×1440`. When Pro Photo, `RAW/DNG`, `JPEG+RAW`, or full-res still mode is active, `CameraSessionManager` must unbind `VideoCapture` so still pipelines achieve native `4080×3060` (`RAW12` / `JPEG` / `HEIF`) on `0` (`3648×2736` `RAW10` on `3×` tele `6`, `4000×3000` `RAW10` on `2`/`1`).
  - **Manual Sensor Bounds:** Standard Camera2 `SENSOR_INFO_EXPOSURE_TIME_RANGE` on S25 caps at `~150ms` (`0`, `2`), `~194ms` (`6`), `~203ms` (`1`), and `~267ms` (`5`); ISO spans `25–3200` on rear wide/tele (`43–3200` front, `48–3200` ultrawide). Manual controls must clamp strictly to queried hardware ranges (with optional, explicitly capability-checked vendor long-exposure evaluation if >`267ms` is pursued later).
  - **Fixed-Focus Ultrawide (`cameraId=2`, `minFocusDistance = 0.0 D`):** Manual focus slider, `AF/MF` switch, `AF-L`, and focus peaking must automatically disable or degrade gracefully when ultrawide (`2` or `0` at `< 1.0×`) is active.
  - **Physical Lens Enumeration (`5` Wide, `6` 3× Telephoto):** `5` and `6` are physical sub-cameras of logical `0` and are absent from `cameraIdList`. Manual lens selection exposes listed IDs (`0`, `1`, `2`, `3`) plus logical zoom/physical routing (`0.6×`, `1×`, `3×`), and OIS capability checks must inspect physical sub-cameras `5`/`6` rather than relying on `0` alone.
  - **Runtime Gating:** `HEIF`/`HEIC`, `10-bit` HDR video, high-FPS (`60fps`), bitrate tiers, and external USB/Bluetooth microphones must be probed dynamically via Camera2/MediaCodec/`AudioManager` and hidden or disabled when unsupported.
- **Verification Gates (run after every phase before finishing):**
  - `npm run verify` (`typecheck`, `lint`, `jest --watchAll=false`)
  - `cd android && ./gradlew testDebugUnitTest assembleDebug`

---

## Execution Checklist

### Phase A — Pro Capability Probing, Manual Controls & AE/AF Lock (`com.shutterly.camera`)
- [x] Extend `CameraCapabilityModels` and `CameraCapabilityInspector` to report Pro still/video capabilities per camera: ISO range, exposure time range (ns), `minFocusDistance` & hyperfocal distance, supported AWB modes & temperature range, OIS availability (checking physical sub-cameras `5`/`6`), supported still formats (`JPEG`, `RAW_SENSOR`, `HEIC`, `JPEG_R`) and resolutions, and supported video profiles (resolutions, FPS ranges, stabilization modes, codecs, 10-bit HDR profiles)
- [x] Implement `ProControlState` and Camera2 interop (`Camera2CameraControl` / `CaptureRequestOptions`) inside `CameraSessionManager` for manual ISO, manual shutter speed, manual focus distance (`CONTROL_AF_MODE_OFF` + `LENS_FOCUS_DISTANCE` with fixed-focus guard), white balance presets + manual Kelvin/RGGB gains where supported, and independent `AF-L` / `AE-L` locks
- [x] Support manual lens selection (`0` Logical, `2` Ultrawide, `1` Front, `3` Front Secondary, plus `1×` / `3×` physical sub-camera metadata attribution) and expose active live exposure telemetry (`iso`, `shutterSpeedNs`, `focusDistanceDiopters`, `colorTemperature`, `afLocked`, `aeLocked`)
- [x] Add typed `NativeCamera` commands and throttled `onProTelemetryChanged` event across `com.shutterly.bridge` and `src/native/`
- [x] Add Kotlin and TypeScript unit tests for manual parameter clamping, fixed-focus/unsupported control guards, AE/AF lock state machine, and bridge payload mapping

### Phase B — Full-Res Still, RAW/DNG, JPEG+RAW, HEIF & Burst Capture (`com.shutterly.camera`, `com.shutterly.media`)
- [x] Update `CameraSessionManager` stream binding policy so Pro Photo / RAW / Full-Res modes unbind `VideoCapture` and bind high-resolution `ImageCapture` / RAW streams (`4080×3060` on S25 `cameraId=0`)
- [x] Implement Camera2 `RAW_SENSOR` capture + `DngCreator` pipeline inside `com.shutterly.camera` / `com.shutterly.media` (embedding `CameraCharacteristics`, `CaptureResult`, orientation, timestamp, and lens metadata) saving valid `.dng` files to `MediaStore.Images` (`Pictures/Shutterly`)
- [x] Implement simultaneous `JPEG + RAW` capture mode returning paired URIs, shared capture group ID, and unified thumbnail/metadata payload
- [x] Implement capability-gated `HEIC`/`HEIF` capture format and user-selectable capture resolution per aspect ratio (`4:3`, `16:9`, `1:1`)
- [x] Implement bounded burst capture (`startBurstCapture`, `stopBurstCapture`) with in-flight frame budget, shutter progress callbacks, and non-blocking `MediaStore` persistence
- [x] Add unit tests for `DngCreator` metadata wiring, `JPEG+RAW` pairing, HEIF gating, resolution selection, and burst lifecycle/backpressure

### Phase C — Native Monitoring Tools: Histogram, Focus Peaking & Zebra Warnings (`com.shutterly.camera`, `com.shutterly.bridge`)
- [x] Attach a lightweight `ImageAnalysis` (`STRATEGY_KEEP_ONLY_LATEST`, `OUTPUT_IMAGE_FORMAT_YUV_420_888`) stream in `CameraSessionManager` only when monitoring tools (histogram, focus peaking, or zebras) are enabled
- [x] Implement fast Kotlin luminance (and optional RGB) histogram sampler computing normalized 64-bin arrays on a background analyzer executor and emitting throttled `onHistogramUpdated` events across `NativeCamera`
- [x] Implement native GPU/overlay rendering inside `ShutterlyCameraPreviewView` for **Focus Peaking** (edge intensity on Y plane with configurable color/sensitivity, auto-disabled on fixed-focus lenses) and **Zebra Exposure Warnings** (configurable highlight threshold e.g. `90%–100%`) without passing image buffers to JS
- [x] Add unit tests for histogram bin normalization, peaking/zebra threshold math, analyzer lifecycle cleanup, and bridge event throttling

### Phase D — Advanced Video Controls, External Audio & Custom Presets (`com.shutterly.camera`, `com.shutterly.media`)
- [x] Extend `CameraSessionManager` video pipeline with capability-gated resolution (`720p`, `1080p`, `4K UHD`, `8K` if supported), frame rate (`24`, `30`, `60` fps), video stabilization (CameraX `setVideoStabilizationEnabled` / Camera2 OIS+EIS), codec (`H.264`, `HEVC`), bitrate tiers, and 10-bit HDR (`HLG` / `HDR10` where supported)
- [x] Implement external audio input detection and routing (`AudioManager.GET_DEVICES_INPUTS` for wired/USB-C/Bluetooth mics + `onAudioInputsChanged` event) with automatic fallback to built-in mic or silent recording
- [x] Implement `ProPresetsStore` in `com.shutterly.media` (`DataStore` JSON persistence) for saving, loading, renaming, and deleting custom shooting presets (lens, capture format, ISO/shutter/WB/focus mode, video profile)
- [x] Add unit tests for video profile capability filtering, HDR/stabilization compatibility guards, audio device mapping, and preset serialization/persistence

### Phase E — Pro Mode & Advanced Video UI + Metadata Inspector (`src/features/camera`, `src/shared`)
- [x] Add `Photo` / `Pro` / `Video` mode selector and Pro HUD layout in `src/features/camera/` built from `src/shared/` tokens and primitives
- [x] Implement Pro manual control bar & precision dial/slider drawer: ISO, Shutter Speed, Manual Focus (`AF`/`MF`, `AF-L`, `AE-L`), White Balance (presets + Kelvin), EV, and Manual Lens selector (`0.6×`, `1×`, `3×`, Front) with automatic hiding/disabling for unsupported or fixed-focus capabilities
- [x] Implement Format & Resolution selector (`JPEG`, `RAW`, `JPEG+RAW`, `HEIF`), Burst shutter behavior with live frame count badge, Live Histogram overlay widget, Peaking & Zebra toggles, and Custom Shooting Presets drawer
- [x] Implement Advanced Video settings sheet (Resolution, FPS, Stabilization, Codec, Bitrate, HDR, Audio input selector) and Capture Metadata Inspector modal (EXIF/DNG tags: resolution, format, lens, focal length, aperture, ISO, shutter, EV, file size) accessible from the latest-capture preview
- [x] Add Jest component and `useCameraController` hook tests covering capability gating, Pro dial clamping/locks, preset apply/save, and metadata inspection

### Phase F — S25 Hardware Endurance & Acceptance Verification
*(Living device test log: [02-pro-camera-manual-qa.md](./02-pro-camera-manual-qa.md))*
- [x] Run full verification gates (`npm run verify` and `cd android && ./gradlew testDebugUnitTest assembleDebug`)
- [x] Verify on Samsung Galaxy S25 (`SM-S931B`):
  - [x] Manual ISO (`25–3200`), shutter speed (`1/20,000s–150ms`), manual focus (`0.0–10.0 D`), white balance, `AF-L`, and `AE-L` noticeably affect live preview and captured output
  - [x] Full-res `4080×3060` `RAW12` `.dng` and `JPEG+RAW` pairs save cleanly to `Pictures/Shutterly` with valid EXIF/DNG tags and open cleanly in external DNG viewers/editors
  - [x] Burst capture saves multi-frame sequences smoothly without OOM or stuck shutter state
  - [x] Live histogram, focus peaking, and zebra warnings run alongside `>= 30 FPS` preview and disable peaking cleanly on ultrawide (`cameraId=2`)
  - [x] Advanced video (`4K 60fps` / `1080p 60fps`, stabilization, `HEVC`, 10-bit HDR, and external mic detection if connected) records playable MP4s to `Movies/Shutterly`
  - [x] Custom presets survive app restarts and unsupported controls remain disabled/hidden
- [x] Update [CAMERA_CAPABILITY_MATRIX.md](../CAMERA_CAPABILITY_MATRIX.md), this spec's checklist/deviations, and [roadmap/README.md](./README.md)

---

## Acceptance Criteria
1. Manual controls (ISO, shutter speed, manual focus, white balance, EV, AF-L, AE-L) accurately drive hardware `CaptureRequest` parameters within queried device bounds.
2. `RAW/DNG` (`4080×3060` on S25 `0`) and `JPEG+RAW` captures produce valid, readable `.dng` and `.jpg` files in `MediaStore` with accurate EXIF/DNG metadata.
3. Unsupported or fixed-focus controls (e.g., manual focus & focus peaking on S25 ultrawide `2`) degrade, disable, or hide gracefully based on runtime capability probing.
4. Real-time histogram, focus peaking, and zebra warnings operate entirely in native Kotlin/preview surfaces with zero raw frame copies across the JS bridge.
5. Advanced video options (resolution, FPS, stabilization, codec, bitrate, HDR, external audio) accurately reflect S25 hardware capabilities and record cleanly without camera instability.
6. Custom shooting presets persist across app restarts and restore matching Pro/Video configurations cleanly.

## Deviations & Notes
- **Phase F (`CameraSessionBackend.kt`, `JPEG+RAW` simultaneous capture):** Live S25 testing caught a CameraX `1.5.2` `takePicture(rawOptions, jpegOptions, ...)` concurrency issue where `ProcessingNode` invokes `OnImageSavedCallback.onImageSaved` twice (`IllegalStateException: Already resumed` on `pool-7-thread-1`). Guarded `captureRawAndJpegToFiles` (plus `captureJpegToFile` / `captureRawToFile`) with an `AtomicBoolean` completion gate, `continuation.isActive`, and non-empty `rawOutputFile` + `jpegOutputFile` checks before resuming.
- **Phase F (`BottomSheetModal.tsx`, `ProPresetsModal.tsx`):** Wrapped `BottomSheetModal` content in `KeyboardAvoidingView` (`keyboardShouldPersistTaps="handled"` on `ScrollView`) and added `onSubmitEditing` / `returnKeyType="done"` on preset name inputs after S25 soft-keyboard overlap hid the `Save` button.
- **Phase F (S25 Hardware Observations):** Standalone & paired `RAW12` `.dng` files embed `ActiveArea=(0, 0, 3060, 4080)` with `DefaultCropSize=(4064, 3044)` and `WhiteLevel=4095`. S25 probes `HLG10` (`HEVC Main 10`) as supported and disables `HDR10` and `8K`; selecting `60 fps` with CameraX `Preview + VideoCapture` falls back via `QualitySelector` to `1920×1080` (`59.98 fps`, `75.2 Mbps` `HEVC Main 10` `HLG10` / `H.264`), whereas `4K 30 fps` records at `3840×2160` (`2160×3840` portrait).
