# Samsung Galaxy S25 Camera Capability Matrix

**Reference Device:** Samsung Galaxy S25 (`SM-S931B`, `pa1q` / `pa1qxins`)  
**Android SDK:** `36`  
**Runtime Validation Date:** 2026-12-12  
**Validation Source:** Live `NativeCamera` TurboModule (`CameraCapabilityInspector` + `CameraSessionManager`) and `dumpsys media.camera` cross-check on device (`192.168.29.84:43357`)

---

## 1. Enumeration Summary

- **Listed Camera2 IDs (`cameraIdList`):** `4` (`0`, `1`, `2`, `3`)
- **Physical-Only Sub-Camera IDs (`physicalCameraIds`):** `2` (`5`, `6`)
- **Total Enumerated Cameras:** `6`
- **CameraX `ProcessCameraProvider`:** Available (`true`)
- **CameraX `ExtensionsManager`:** Available (`true`)
- **Concurrent Camera Combinations (`dumpsys media.camera`):** `{ 1, 0 }` (Front + Back logical concurrent support)

---

## 2. Per-Camera Hardware & Optical Matrix

| Camera ID | Role / Lens | Visibility | Parents / Sub-IDs | Facing | HW Level | Focal (mm) | Aperture | Sensor Size (mm) | Pixel / Active Array |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **`0`** | Back Logical Multi-Camera (Wide default) | Listed (`cameraIdList`) | Sub-IDs: `2, 5, 6` | `BACK` | `LEVEL_3` | `5.4` | `f/1.8` | `8.16 × 6.12` | `4080 × 3060` (`12.48 MP`) |
| **`1`** | Front Main (Full FOV) | Listed (`cameraIdList`) | — | `FRONT` | `FULL` | `3.3` | `f/2.2` | `4.48 × 3.36` | `4000 × 3000` (`12.0 MP`) |
| **`2`** | Back Ultrawide | Listed & Physical Sub of `0` | Parent: `0` | `BACK` | `LIMITED` | `2.2` | `f/2.2` | `5.60 × 4.20` | `4000 × 3000` (`12.0 MP`) |
| **`3`** | Front Cropped / Secondary Stream | Listed (`cameraIdList`) | — | `FRONT` | `FULL` | `3.3` | `f/2.2` | `3.80 × 2.85` | `3392 × 2544` (`8.63 MP`) |
| **`5`** | Back Main Wide (Physical Sensor) | Physical-only | Parent: `0` | `BACK` | `LEVEL_3` | `5.4` | `f/1.8` | `8.16 × 6.12` | `4080 × 3060` (`12.48 MP`) |
| **`6`** | Back 3× Telephoto (Physical Sensor) | Physical-only | Parent: `0` | `BACK` | `LIMITED` | `7.0` | `f/2.4` | `3.65 × 2.74` | `3648 × 2736` (`9.98 MP`) |

---

## 3. Capabilities, Streams & RAW Support

| Camera ID | `RAW` Capability | RAW Formats & Max Size | Max `JPEG` / `YUV` / `PRIVATE` | `JPEG_R` (Ultra HDR) | `10-bit` Dynamic Range | `MANUAL_SENSOR` | Max-Res Stream Map |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **`0`** | `true` | `RAW_SENSOR`, `RAW_PRIVATE`, `RAW12` (`4080×3060`, `12.48 MP`) | `4080×3060` (`26` sizes) | `4080×3060` (`26` sizes) | `true` | `true` | None (`[]`) |
| **`1`** | `true` | `RAW_SENSOR`, `RAW_PRIVATE`, `RAW10` (`4000×3000`, `12.0 MP`) | `4000×3000` (`24` sizes) | `4000×3000` (`24` sizes) | `true` | `true` | None (`[]`) |
| **`2`** | `true` | `RAW_SENSOR`, `RAW_PRIVATE`, `RAW10` (`4000×3000`, `12.0 MP`) | `4000×3000` (`21` sizes) | `4000×3000` (`21` sizes) | `true` | `true` | None (`[]`) |
| **`3`** | `true` | `RAW_SENSOR`, `RAW_PRIVATE`, `RAW10` (`3392×2544`, `8.63 MP`) | `3392×2544` (`21` sizes) | `3392×2544` (`21` sizes) | `true` | `true` | None (`[]`) |
| **`5`** | `true` | `RAW_SENSOR`, `RAW_PRIVATE`, `RAW12` (`4080×3060`, `12.48 MP`) | `4080×3060` (`26` sizes) | Not exposed | `true` | `true` | `1920×1080` (`JPEG`, `YUV_420_888`, `PRIVATE`) |
| **`6`** | `true` | `RAW_SENSOR`, `RAW_PRIVATE`, `RAW10` (`3648×2736`, `9.98 MP`) | `3648×2736` (`19` sizes) | Not exposed | `true` | `true` | None (`[]`) |

All 6 cameras also advertise: `BACKWARD_COMPATIBLE`, `CONSTRAINED_HIGH_SPEED_VIDEO`, `PRIVATE_REPROCESSING`, `READ_SENSOR_SETTINGS`, `MANUAL_POST_PROCESSING`, `BURST_CAPTURE`, `STREAM_USE_CASE`, and `COLOR_SPACE_PROFILES`. Cameras `0`, `2`, and `5` additionally expose `YUV_REPROCESSING`.

---

## 4. Manual Sensor & Optical Control Ranges

| Camera ID | ISO Range (Max Analog) | Camera2 Exposure Range (ns) | Focus Calibration / Min Focus (D) | Hyperfocal (D) | Zoom Ratio Range | AE Comp Range / Step | OIS Reported |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **`0`** | `25 – 3200` (`403`) | `49,854 – 149,993,768` (~`1/20,000s – 150ms`) | `APPROXIMATE` / `10.0` | `0.247` | `0.6× – 10.0×` | `-20..20` (`0.1 EV`) | Logical `0` (via sub-cams) |
| **`1`** | `43 – 3200` (`345`) | `80,645 – 203,137,696` (~`1/12,400s – 203ms`) | `APPROXIMATE` / `5.0` | `0.453` | `1.0× – 8.0×` | `-20..20` (`0.1 EV`) | `OFF` (`0`) |
| **`2`** | `48 – 3200` (`387`) | `49,854 – 149,993,768` (~`1/20,000s – 150ms`) | `APPROXIMATE` / `0.0` (Fixed) | `1.273` | `1.0× – 8.0×` | `-20..20` (`0.1 EV`) | `OFF` (`0`) |
| **`3`** | `43 – 3200` (`345`) | `32,196 – 203,175,794` (~`1/31,000s – 203ms`) | `APPROXIMATE` / `5.0` | `0.453` | `1.0× – 8.0×` | `-20..20` (`0.1 EV`) | `OFF` (`0`) |
| **`5`** | `25 – 3200` (`403`) | `22,801 – 266,564,166` (~`1/43,800s – 267ms`) | `APPROXIMATE` / `10.0` | `0.247` | `1.0× – 8.0×` | `-20..20` (`0.1 EV`) | `OFF`, `ON` (`[0, 1]`) |
| **`6`** | `25 – 3200` (`393`) | `32,531 – 193,768,535` (~`1/30,700s – 194ms`) | `APPROXIMATE` / `2.5` | `0.098` | `1.0× – 8.0×` | `-20..20` (`0.1 EV`) | `OFF`, `ON` (`[0, 1]`) |

---

## 5. CameraX Extensions Support

Queried via `ExtensionsManager.getInstanceAsync(...)` across `ProcessCameraProvider.availableCameraInfos` (listed IDs `0, 1, 2, 3`):

| Camera ID | `AUTO` | `BOKEH` | `HDR` | `NIGHT` | `FACE_RETOUCH` |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **`0` (Back Logical)** | `false` | `true` | `false` | `true` | `true` |
| **`1` (Front)** | `false` | `true` | `false` | `true` | `true` |
| **`2` (Back Ultrawide)** | `false` | `true` | `false` | `true` | `true` |
| **`3` (Front Secondary)** | `false` | `true` | `false` | `true` | `true` |
| **`5`, `6` (Physical-Only)** | `n/a` | `n/a` | `n/a` | `n/a` | `n/a` |

---

## 6. CameraX Preview & Single JPEG Capture Smoke Validation

- **Back Preview Binding:** `CameraSessionManager.startPreview(BACK)` resolved to `cameraId=0`, `surfaceAttached=true` (`PreviewView.ImplementationMode.COMPATIBLE` inside Fabric `ShutterlyCameraPreviewView`).
- **Back Single JPEG Capture:** `captureSmokeJpeg()` saved `shutterly_smoke_1797066993814.jpg` in `cache/smoke_captures/` (`4080×3060`, `635,738` bytes, `1495 ms`).
- **Front Lens Switch & Unbind:** Switching to `FRONT` resolved cleanly to `cameraId=1`, `surfaceAttached=true`, and `stopPreview()` unbound cleanly with zero errors in Logcat.

---

## 7. Hardware Constraints & Architectural Notes for Milestones 1–3

1. **Physical Telephoto (`6`) and Physical Main (`5`) are NOT in `cameraIdList`:**
   - CameraX `availableCameraInfos` only exposes listed IDs (`0, 1, 2, 3`). To reach the `3×` telephoto (`cameraId=6`, `7.0mm`, `f/2.4`) or isolate the physical main wide (`cameraId=5`), M1/M2 must either drive zoom ratio (`1.0×` / `3.0×` via `0` logical multi-camera) or use Camera2 physical stream configuration (`OutputConfiguration.setPhysicalCameraId`).
2. **Ultrawide (`2`) is Fixed-Focus (`minFocusDistance = 0.0 D`):**
   - Manual focus slider / tap-to-focus distance controls in M2 Pro Mode must disable or hide focus-distance adjustment when Camera `2` (or `0` at `< 1.0×` ultrawide zoom) is active.
3. **Standard Camera2 Shutter Cap vs. Samsung Vendor Exposure Range:**
   - Standard `SENSOR_INFO_EXPOSURE_TIME_RANGE` caps at `~150ms–267ms` (`149,993,768 ns` on `0`/`2`, `266,564,166 ns` on `5`), while `dumpsys media.camera` shows Samsung vendor tag `samsung.android.sensor.info.exposureTimeRange` spanning `83,333 ns – 30,000,000,000 ns` (`30s`). M2 Pro controls must clamp manual shutter cleanly to standard Camera2 `SENSOR_INFO_EXPOSURE_TIME_RANGE` by default (and evaluate Samsung vendor tag support explicitly if long-exposure >267ms is needed).
4. **Full-Res 50MP Mode Not Exposed on Standard Camera2 `SCALER_STREAM_CONFIGURATION_MAP`:**
   - Default Camera2 RAW and JPEG streams top out at `4080×3060` (`12.48 MP`, `RAW12`) on `0`/`5`. `ULTRA_HIGH_RESOLUTION_SENSOR` is not advertised in standard Camera2 capabilities (`maxResolutionStreamCapabilities` on `5` only lists `1920×1080`). M1/M2 should target `12.48 MP` (`4080×3060`) `JPEG` / `JPEG_R` / `RAW12` as the reliable native capture ceiling on S25.
5. **Logical `0` OIS Flag vs. Physical `5`/`6`:**
   - `LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION` returns `[0]` on logical `0` but `[0, 1]` on physical `5` and `6` (and Samsung vendor `availableOpticalStabilizationOperationMode` `[0, 1, 2, 3]`). Capability checks for OIS should inspect physical sub-cameras `5`/`6` rather than assuming `0` lacks OIS.
6. **CameraX Extensions Support:**
   - `BOKEH`, `NIGHT`, and `FACE_RETOUCH` are supported on all 4 listed cameras; `AUTO` and `HDR` return `false` on S25. UI extension selectors must gate on `isExtensionAvailable`.
7. **Simultaneous `Preview + ImageCapture + VideoCapture(UHD)` Stream Combination (`cameraId=0`):**
   - CameraX `1.5.2` binds all 3 use cases simultaneously on logical `0` (`LEVEL_3`) without falling back, selecting `1440×1080` (`Preview`), `1920×1440` (`ImageCapture` `4:3`), and `3840×2160` (`VideoCapture` `UHD`).
   - Because `VideoCapture(Quality.UHD)` is simultaneously active, `4:3` `ImageCapture` resolves to `1920×1440` (`2.76 MP`, `1:1` crop `1440×1440`) and `16:9` `ImageCapture` resolves to `3840×2160` (`8.29 MP`), whereas standalone `Preview + ImageCapture` (without `VideoCapture`) resolves `4:3` to `4080×3060` (`12.48 MP`). M2 full-res/RAW still capture should unbind `VideoCapture` when `12.48 MP` / `RAW12` stills are selected.

---

## 8. Milestone 1 Hardware Endurance & Acceptance Results (`2026-12-12`)

- **Rapid Lens & Camera Flip Endurance:** `20×` cycles of `0.6×` / `1×` / `3×` presets (`60` switches) + `20×` cycles of front/rear camera flips (`40` switches between `cameraId=0` and `cameraId=1`) completed with `0` crashes, `0` logcat errors, `surfaceAttached=true` across all transitions, and `TOTAL PSS` `277,052 KB` → `282,694 KB` (`+5.6 MB`).
- **Controls & Ultrawide Fixed-Focus Fallback:** Tap-to-focus, inline EV slider (`-1.4 EV` to `+1.4 EV`), flash/torch cycling (`OFF` → `AUTO` → `ON` → `TORCH`), `3×3` grid, horizon level sensor readout, `3s` timer countdown, and `0.6×` ultrawide fixed-focus degradation (`FF` indicator + `AE • FIXED` badge) verified on device.
- **Photo & EXIF Verification (`Pictures/Shutterly`):** `4:3` (`1920×1440`), `16:9` (`3840×2160`), and `1:1` (`1440×1440`) JPEGs saved with intact EXIF (`Make=samsung`, `Model=SM-S931B`, `LensModel=Shutterly Camera 0 (5.4mm)`, `FNumber=1.8`, `FocalLength=5.4`, `ISOSpeedRatings`, `ExposureTime`, `ExposureBiasValue`, `DateTimeOriginal`, `Orientation=6`) and thumbnail modal preview.
- **Video Recording Verification (`Movies/Shutterly`):** `start` → `pause` → `resume` → `stop` MP4 (`2160×3840` 4K portrait, `43.07s`, `272,896,523` bytes with audio) verified playable and frame-decodable (`isPlayable=true`, `29.93 fps` video + audio track).
- **Lifecycle Recovery:** Clean preview recovery (`surfaceAttached=true`, zero error banners) across Home/Settings app switches and device screen sleep (`mWakefulness=Dozing`) / wake-unlock.

---

## 9. Milestone 2 Hardware Endurance & Acceptance Results (`2026-12-13`)

- **Pro Manual Controls & Lens Routing (`SM-S931B`):**
  - Verified live viewfinder & EXIF response across manual ISO (`25–3200`), shutter (`1/20,059s–1/7s`), manual focus (`0.0–10.0 D`), manual Kelvin (`2000K–10000K`), `AF-L`, `AE-L`, and `AUTO` reset. Captured manual Pro JPEG (`SHT_20261213_001326_709.jpg`) resolved to `4080×3060` with `ISOSpeedRatings=815`, `ExposureTime=0.008s` (`1/125s`), `FNumber=1.8`, `FocalLength=5.4`, and `LensModel=Shutterly Camera 0/5 (5.4mm)`.
  - Verified live telemetry & optical switching across `0.6× UW (FF)` (`cameraId=2`, `f/2.2`, `2.2mm`), `1× Wide` (`5.4mm`, `f/1.8`), `3× Tele` (`7.0mm`, `f/2.4`), and `Front Selfie` (`3.3mm`, `f/2.2`), with automatic fixed-focus guards (`FF` badge, `MF FF`, `AF-L` disabled, `PEAK FF` disabled) on `cameraId=2`.
- **Full-Res Still, RAW/DNG, JPEG+RAW, HEIF & Burst (`Pictures/Shutterly`):**
  - Standalone `RAW (DNG)` (`SHT_20261213_001620_431.dng`, `24,999,612` bytes) verified as valid Adobe DNG (`com.adobe.raw-image`, `ActiveArea 4080×3060`, `DefaultCropSize 4064×3044`, `WhiteLevel=4095` 12-bit `RAW12`, `ImageDescription` with `Shutterly Camera 0/5`).
  - Simultaneous `JPEG + RAW` (`SHT_20261213_002125_222.jpg` `4,832,106` bytes `4080×3060` + `SHT_20261213_002125_222.dng` `24,999,544` bytes) saved with matching base name, `Group ID`, and paired RAW card in `LatestCaptureModal`. Fixed CameraX `1.5.2` `takePicture(rawOptions, jpegOptions)` double-`onImageSaved` callback race in `CameraSessionBackend.kt` during live testing.
  - `HEIF` (`SHT_20261213_002237_507.heic`, `312,863` bytes, `3060×4080` portrait `public.heic`) and bounded `JPEG` burst (`5` full-res frames `_B01`..`_B05`, live `BURST` badge, `TOTAL PSS 318,813 KB`, zero OOM/stuck shutter) verified on device.
- **Native Monitoring Tools (`LiveHistogramOverlay` & `MonitoringOverlayView`):**
  - 64-bin `LUMA` / `RGB` histogram, red Focus Peaking, and `95%` Zebra exposure warnings ran simultaneously with `351` rendered frames at `7ms` 50th / `15ms` 90th percentile (`dumpsys gfxinfo`, smooth `>= 30 FPS`). Switching to `0.6×` cleanly disabled peaking (`PEAK FF`) and cleared the peaking overlay.
- **Advanced Video, External Audio & Presets (`Movies/Shutterly`):**
  - Runtime gating matched S25 capabilities: `720P`/`1080P`/`4K` (`8K` disabled), `24`/`30`/`60` fps, `Off`/`EIS`/`OIS`/`OIS+EIS`, `SDR 8-bit` / `HLG 10-bit` (`HDR10 10-bit` disabled; `H.264` disabled when `HLG 10-bit` active), and `H.264`/`HEVC`.
  - Detected live USB-C microphone (`USB-Audio - AB13X USB Audio`) with `Auto (External Priority)` routing and automatic fallback to `SM-S931B (BUILTIN)` on disconnect.
  - Recorded `SHT_20261213_002556_608.mp4` (`HEVC Main 10`, `yuv420p10le`, `bt2020nc` / `arib-std-b67` HLG10, `59.98 fps`, `75.2 Mbps`, AAC `48 kHz` stereo) and `SHT_20261213_002644_569.mp4` (`H.264`, `59.98 fps`). Note: under `60 fps` target frame rate, CameraX `QualitySelector` resolved `Preview + VideoCapture` to `1920×1080` (vs `4K` at `30 fps`).
  - Custom presets persisted in `ProPresetsStore` across `am force-stop` cold restart and restored cleanly (`BottomSheetModal` updated with `KeyboardAvoidingView` for soft-keyboard clearance).

---

## 10. Milestone 3 Guided Photography Hardware Observations (`2026-12-15` / `2026-12-26`)

- **Reference Import, Cutout & Immutability (`SM-S931B`):**
  - `ACTION_OPEN_DOCUMENT` picker import copies the source into app-managed `files/guided/references/<id>/` without mutating the original (SHA-256 of `Download/GuidedTest/guided-ref-man.jpg` unchanged before/after; managed copy matches source hash).
  - Full-body standing reference (`600×853`) analyzed to `READY` (`100%` pose confidence) with `thumb.jpg` and `person_mask.png` (`600×853` RGBA) generated; the cutout preserves the photo's original RGB pixels with mask confidence as alpha (no white silhouette).
  - Pose extraction requires visible shoulders and hips; a waist-up street portrait failed analysis with retryable `Analysis Failed` rather than crashing.
- **Guided Overlay & Lens Switching:**
  - Full-image and person-only overlay modes, opacity (`10%–100%`), scale, `±90°`/rotation, X/Y offset, drag, and reset verified in Guided mode.
  - Overlay stays rendered across rear (`cameraId=0`) and front (`cameraId=1`) preview switching; front-camera landmarks are mirrored/swapped in native coordinates per Phase E fix.
- **Guided Session, Captures & Compare:**
  - Three manual guided captures saved to `Pictures/Shutterly` as `4080×3060` JPEG (~`4.1 MB` each) and grouped into one session (`2026-12-15`); four additional captures (`4000×3000` JPEG, ~`2.2 MB` each) recorded on `2026-12-26` with `Compare (4)`. Session Compare displayed attempt navigation, manual/rear badges, split reveal, and side-by-side panes.
- **Standalone Offline Release APK & Performance (`2026-12-26`):**
  - Standalone debug-signed `app-release.apk` (`141 MB`, all ABIs, bundling `assets/index.android.bundle` + `assets/models/pose_landmarker_lite.task`) launched offline with zero Metro while preserving existing reference data.
  - **Preview FPS (`SurfaceFlinger --latency`):** **`30.0 FPS`** (`refresh_hz=60.0`, `avg_delta_ms=33.3 ms`, `max_delta_ms=50.0 ms`); UI `gfxinfo`: `2.11%` janky (`p50=5 ms`, `p90=6 ms`, `p95=9 ms`, `p99=32 ms`).
  - **Guided CV Analysis (`GuidedFrameAnalyzer`, `640×480` `ImageAnalysis`):** **`14.4–14.9 FPS`** (`avg 32.5–45.1 ms` per frame) after fixing recycled-bitmap dimension reads (`0` warnings) and raising `DEFAULT_FACE_DETECTION_INTERVAL_MS` from `250 ms` → `1_000 ms` (`~1.03 s` actual cadence). Because `FrameStreamBudget` sets `DEFAULT_TARGET_FPS = 20` (`minIntervalMs = 50 ms`), a `30 FPS` camera stream naturally caps delivered frames at `15.0 FPS` (`66.7 ms` spacing).
  - **Live Acceptance:** User confirmed Airplane Mode live pose estimation/cues and stability-gated auto-capture (without duplicate spam under noisy motion) working on S25.
