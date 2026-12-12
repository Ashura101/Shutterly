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
