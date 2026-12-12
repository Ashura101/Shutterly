# Milestone 2 Manual Device Testing Checklist (Samsung Galaxy S25)

**Target Device:** Samsung Galaxy S25 (`SM-S931B`)  
**Purpose:** Living record of hands-on verification points accumulated across M2 Phases A–E, to be executed on the physical phone at the end of M2 (Phase F).  
**Related Spec:** [02-pro-camera.md](./02-pro-camera.md) | **Hardware Reference:** [CAMERA_CAPABILITY_MATRIX.md](../CAMERA_CAPABILITY_MATRIX.md)

---

## Pre-Test Setup
- [x] Build and install latest debug/release APK on Samsung Galaxy S25 (`SM-S931B`).
- [x] Grant `CAMERA`, `RECORD_AUDIO`, and media/storage permissions on first launch (also test permission-denied fallback once if needed).
- [x] Clear or note existing files in `Pictures/Shutterly` and `Movies/Shutterly` before starting so new captures are easy to inspect.
- [x] Optional: Keep `adb logcat` or a DNG-capable viewer (Samsung Gallery / Snapseed / Lightroom) handy to inspect `.dng` and `.heic` outputs. *(Inspected with macOS ImageIO `CGImageSource`, `sips`, and `ffprobe`.)*

---

## 1. Phase A — Pro Capability Probing, Manual Controls & AE/AF Lock
*(Executed on `SM-S931B` via wireless ADB `2026-12-13`)*

- [x] **Capability Matrix Sanity (`getCameraCapabilities`):**
  - Rear Wide (`0`/`5`): ISO `25–3200`, shutter `~1/20,000s–150ms`, focus `0.0–10.0 D`, OIS reported `true` (via physical `5`/`6`).
  - Ultrawide (`2`): ISO `48–3200`, fixed focus (`minFocusDistance = 0.0 D`), OIS `false`.
  - 3× Telephoto (`6` via `0` at `3.0×`): ISO `25–3200`, shutter `~1/30,700s–194ms`, focus `0.0–2.5 D`, OIS `true`.
  - Front (`1` & `3`): ISO `43–3200`, focus `0.0–5.0 D`, OIS `false`.
- [x] **Manual ISO (`25–3200`):**
  - Swept ISO (`400`, `800`, `3200`) in `Pro` mode; confirmed live preview brightness and captured EXIF (`ISOSpeedRatings=815` on `ISO 800` request) match.
- [x] **Manual Shutter Speed (`1/20,000s – 150ms`):**
  - Verified hardware shutter stops (`1/20059s`, `1/4000s`, `1/125s`, `1/7s`), live brightness change, and matching EXIF (`ExposureTime=0.008` for `1/125s`).
  - Verified setting ISO or Shutter independently keeps the other parameter metered smoothly.
- [x] **Manual Focus (`AF` / `MF`) & Fixed-Focus Ultrawide Guard:**
  - On `1×` (`0.0–10.0 D`), verified manual focus `MF 7.2 D` shifts focus close cleanly; `0.0–10.0 D` range and `Hyperfocal (0.2D)` confirmed.
  - On `3×`, verified `7.0mm` / `f/2.4` telemetry and active focus controls.
  - Switched to `0.6×` / Ultrawide (`cameraId=2`): confirmed `FF`, `MF FF`, `AF-L`, and `PEAK FF` disable cleanly without crashes.
- [x] **White Balance Presets & Manual Kelvin:**
  - Tested manual Kelvin (`2400K` warm/cool shift on live viewfinder + `pro-telemetry-strip`) alongside `AWB`, `Tungsten`, `Fluorescent`, `Daylight`, `Cloudy` preset chips.
- [x] **Independent `AF-L` & `AE-L` Locks + Reset:**
  - Verified `AF-L`, `AE-L`, and `AUTO` reset (releasing locks and restoring `ISO`/`S`/`AF`/`AWB`).
- [x] **Manual Lens Selector (`0.6×`, `1×`, `3×`, Front `1`, Front Secondary `3`):**
  - Switched across `0.6× UW (FF)` (`2.2mm`, `f/2.2`), `1× Wide` (`5.4mm`, `f/1.8`), `3× Tele` (`7.0mm`, `f/2.4`), and `Front Selfie` (`3.3mm`, `f/2.2`) without preview blackouts.

---

## 2. Phase B — Full-Res Still, RAW/DNG, JPEG+RAW, HEIF, Resolution & Burst Capture
*(Executed on `SM-S931B` via wireless ADB `2026-12-13`)*

- [x] **Full-Res Still Binding (`4080×3060` vs. `1920×1440`):**
  - Verified `Pro` mode unbinds `VideoCapture` and resolves `4:3` stills to `4080×3060` (`SHT_20261213_001326_709.jpg`), and switching back to `VIDEO` rebinds `VideoCapture` cleanly.
- [x] **Standalone `RAW / DNG` Capture:**
  - Captured `SHT_20261213_001620_431.dng` (`24,999,612` bytes, `com.adobe.raw-image`, `ActiveArea 4080×3060`, `DefaultCropSize 4064×3044`, `WhiteLevel=4095` 12-bit RAW12, `ImageDescription` with `Shutterly Camera 0/5 (5.4mm f/1.8)`).
- [x] **Simultaneous `JPEG + RAW` Capture:**
  - Captured `SHT_20261213_002125_222.jpg` (`4,832,106` bytes `4080×3060`) + `SHT_20261213_002125_222.dng` (`24,999,544` bytes) with matching base name, `Group ID`, and paired RAW/DNG card in `Capture Metadata Inspector` (after fixing CameraX `1.5.2` double-`onImageSaved` callback race in `CameraSessionBackend.kt`).
- [x] **Capability-Gated `HEIC` / `HEIF` Capture:**
  - Confirmed `HEIF` enabled on S25; captured `SHT_20261213_002237_507.heic` (`312,863` bytes, `public.heic`, `3060×4080` portrait upright).
- [x] **User-Selectable Capture Resolution per Aspect Ratio:**
  - Verified `Format & Monitoring` lists S25 aspect-gated resolutions (`4080×3060`, `4000×3000`, `3648×2736`, `1920×1440`, etc.) and switching back to `Max Auto` resolves to full-res `4080×3060`.
- [x] **Bounded Burst Capture:**
  - Executed `5`-frame full-res `JPEG` burst (`_B01`..`_B05`) with live `BURST` frame-count badge, clean shutter unlock after release, and `TOTAL PSS 318,813 KB` (zero OOM).

---

## 3. Phase C — Native Monitoring Tools (Histogram, Focus Peaking & Zebras)

- [x] **Live 64-Bin Luminance & RGB Histogram (`HIST` / `LiveHistogramOverlay`):**
  - Verified `HIST` toggle, live `LUMA` / `RGB` mode tap-switching, 64-bin bars, mean luminance `%`, and highlight clip indicator (`85%` red clip dot under overexposure).
- [x] **Focus Peaking (`PEAK` / `MonitoringOverlayView` & Ultrawide Guard):**
  - Verified red edge peaking overlay on `1×` and automatic `PEAK FF` disable + overlay clear on `0.6×` (`cameraId=2`).
- [x] **Zebra Exposure Warnings (`ZEBRA` & Threshold Slider) + `>= 30 FPS` Preview:**
  - Verified `ZEBRA 95%` stripes over clipped highlights (`ISO 3200` + `1/7s`), simultaneous Histogram + Peaking + Zebras (`351` frames at `7ms` p50 / `15ms` p90 via `dumpsys gfxinfo`), and clean disable.

---

## 4. Phase D — Advanced Video, External Audio & Custom Presets

- [x] **Capability-Gated Advanced Video Settings (`VideoSettingsModal`):**
  - Verified S25 capability gating (`720P`/`1080P`/`4K` enabled, `8K` disabled; `24`/`30`/`60` fps; `Off`/`EIS`/`OIS`/`OIS + EIS`; `SDR 8-bit` & `HLG 10-bit` enabled, `HDR10 10-bit` disabled; `H.264` disabled under `HLG 10-bit`).
  - Recorded `SHT_20261213_002556_608.mp4` (`HEVC Main 10`, `yuv420p10le`, `bt2020nc` / `arib-std-b67` HLG10, `59.98 fps`, `75.2 Mbps`, AAC `48 kHz` stereo) and `SHT_20261213_002644_569.mp4` (`H.264`, `59.98 fps`). Note: `60 fps` resolved via CameraX `QualitySelector` to `1920×1080`.
- [x] **External Audio Input Detection & Routing (`AudioInputMonitor`):**
  - Verified live detection of `USB-Audio - AB13X USB Audio [USB]` with `Auto (External Priority)` routing into MP4 AAC track, and live fallback to `SM-S931B (BUILTIN)` upon disconnect.
- [x] **Custom Shooting Presets (`ProPresetsModal` & `ProPresetsStore`):**
  - Verified preset save (`BottomSheetModal` `KeyboardAvoidingView` + `onSubmitEditing` fix), `am force-stop` cold-restart persistence, `Apply`, and `Delete`.

---

## 5. Phase E — Pro Mode UI, Advanced Video Sheet & Metadata Inspector

- [x] **`PHOTO` / `PRO` / `VIDEO` Mode Switching & Pro Control Ergonomics:**
  - Verified `PHOTO`, `PRO`, and `VIDEO` transitions, `ProControlsBar` live telemetry strip & precision drawers, and capability-gated disabling on ultrawide `0.6×` (`cameraId=2`) and front camera (`1`).
- [x] **Capture Metadata Inspector (`LatestCaptureModal`):**
  - Verified `Capture Metadata Inspector` on `JPEG + RAW` (`SHT_20261213_002125_222.jpg` + paired `SHT_20261213_002125_222.dng`, `4080×3060`, `Group ID`, `RAW URI`).
