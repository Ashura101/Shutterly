# Milestone 2 Manual Device Testing Checklist (Samsung Galaxy S25)

**Target Device:** Samsung Galaxy S25 (`SM-S931B`)  
**Purpose:** Living record of hands-on verification points accumulated across M2 Phases A–E, to be executed on the physical phone at the end of M2 (Phase F).  
**Related Spec:** [02-pro-camera.md](./02-pro-camera.md) | **Hardware Reference:** [CAMERA_CAPABILITY_MATRIX.md](../CAMERA_CAPABILITY_MATRIX.md)

---

## Pre-Test Setup
- [ ] Build and install latest debug/release APK on Samsung Galaxy S25 (`SM-S931B`).
- [ ] Grant `CAMERA`, `RECORD_AUDIO`, and media/storage permissions on first launch (also test permission-denied fallback once if needed).
- [ ] Clear or note existing files in `Pictures/Shutterly` and `Movies/Shutterly` before starting so new captures are easy to inspect.
- [ ] Optional: Keep `adb logcat` or a DNG-capable viewer (Samsung Gallery / Snapseed / Lightroom) handy to inspect `.dng` and `.heic` outputs.

---

## 1. Phase A — Pro Capability Probing, Manual Controls & AE/AF Lock
*(Native engine ready; UI controls wired in Phase E)*

- [ ] **Capability Matrix Sanity (`getCameraCapabilities`):**
  - Rear Wide (`0`/`5`): ISO `25–3200`, shutter `~1/20,000s–150ms`, focus `0.0–10.0 D`, OIS reported `true` (via physical `5`/`6`).
  - Ultrawide (`2`): ISO `48–3200`, fixed focus (`minFocusDistance = 0.0 D`), OIS `false`.
  - 3× Telephoto (`6` via `0` at `3.0×`): ISO `25–3200`, shutter `~1/30,700s–194ms`, focus `0.0–2.5 D`, OIS `true`.
  - Front (`1` & `3`): ISO `43–3200`, focus `0.0–5.0 D`, OIS `false`.
- [ ] **Manual ISO (`25–3200`):**
  - Sweep ISO from `25` -> `400` -> `3200` in `Pro` mode; confirm live preview brightness and noise visibly change and captured photo EXIF records the requested ISO.
- [ ] **Manual Shutter Speed (`1/20,000s – 150ms`):**
  - Sweep shutter from fast (`1/4000s` or `1/20,000s`) to slow (`1/4s` / `150ms`); confirm motion freeze vs. motion blur / brightness in preview and matching `ExposureTime` in captured EXIF.
  - Verify setting only ISO or only Shutter keeps the other half metered smoothly without black/frozen preview.
- [ ] **Manual Focus (`AF` / `MF`) & Fixed-Focus Ultrawide Guard:**
  - On `1×` (`0.0–10.0 D`), rack focus from infinity (`0.0 D`) to close macro (`10.0 D`) and verify foreground/background sharpness shifts cleanly.
  - On `3×` (`0.0–2.5 D`), verify slider range caps at `2.5 D` and shifts tele focus cleanly.
  - Switch to `0.6×` / Ultrawide (`cameraId=2`): verify manual focus slider, `MF` toggle, and `AF-L` automatically disable or hide gracefully (never crashing or sticking).
- [ ] **White Balance Presets & Manual Kelvin:**
  - Cycle presets (`AUTO`, `DAYLIGHT`, `CLOUDY_DAYLIGHT`, `INCANDESCENT`, `FLUORESCENT`) and sweep manual Kelvin (`2000K` warm -> `5500K` neutral -> `10000K` cool); confirm live viewfinder color shifts accurately and persists into captured photos.
- [ ] **Independent `AF-L` & `AE-L` Locks + Reset:**
  - Lock `AF-L` on a near subject, pan to a distant bright/dark scene: focus stays fixed while exposure adapts (when `AE-L` is off).
  - Lock `AE-L` on a bright window, pan to a darker corner: exposure stays locked without hunting.
  - Reset Pro controls to `AUTO`: confirm `AF-L`/`AE-L` release and continuous AF/AE/AWB resumes.
- [ ] **Manual Lens Selector (`0.6×`, `1×`, `3×`, Front `1`, Front Secondary `3`):**
  - Switch across all lenses in `Pro` mode; confirm live telemetry readout updates active physical lens ID (`2`/`5`/`6`/`1`/`3`), focal length (`2.2mm`, `5.4mm`, `7.0mm`, `3.3mm`), and aperture (`f/2.2`, `f/1.8`, `f/2.4`) without preview blackouts.

---

## 2. Phase B — Full-Res Still, RAW/DNG, JPEG+RAW, HEIF, Resolution & Burst Capture
*(Native engine & bridge ready; UI triggers wired in Phase E)*

- [ ] **Full-Res Still Binding (`4080×3060` vs. `1920×1440`):**
  - In standard `Photo` mode (`4:3`), verify `VideoCapture` can start immediately without rebind delay.
  - Switch to `Pro` mode or `RAW` / `JPEG+RAW` / `Full-Res`: verify `CameraSessionManager` unbinds `VideoCapture` and captured `4:3` stills resolve to native **`4080×3060` (`12.48 MP`)** on `1×` (not capped at `1920×1440`).
  - Switch from `Pro` / `RAW` back to `Video` mode and start recording: verify `VideoCapture` rebinds cleanly and records without error.
- [ ] **Standalone `RAW / DNG` Capture:**
  - Capture `.dng` on `1×` (`4080×3060`), `0.6×` (`4000×3000`), `3×` (`3648×2736`), and Front (`4000×3000`).
  - Confirm `.dng` files appear in `Pictures/Shutterly`, show a valid HUD thumbnail in-app, and open cleanly with true RAW colors/exposure latitude in an external DNG viewer/editor (e.g., Lightroom Mobile / Snapseed / Samsung Gallery).
  - Inspect DNG metadata (ISO, shutter speed, focal length, aperture, orientation in portrait `90°` & landscape `0°`/`270°`, timestamp, Shutterly lens description).
  - Take 3 consecutive `.dng` shots with different manual ISO/shutter values and verify each `.dng` embeds its own shot's metadata (not stale metadata from shot #1).
- [ ] **Simultaneous `JPEG + RAW` Capture:**
  - Capture `JPEG+RAW` in `4:3`, `16:9`, and `1:1` aspect ratios.
  - Confirm BOTH `.jpg` and `.dng` save to `Pictures/Shutterly` with matching timestamp base names (`SHT_...jpg` + `SHT_...dng`).
  - Confirm `.jpg` matches the selected aspect ratio (`4080×3060`, `16:9`, or `3060×3060` `1:1`) while `.dng` remains uncropped native sensor RAW.
  - Confirm the HUD thumbnail and Latest Capture modal display the paired asset cleanly (showing both JPEG and RAW info/sizes).
- [ ] **Capability-Gated `HEIC` / `HEIF` Capture:**
  - Verify whether S25 reports `supportsHeif = true` (via `image/vnd.android.heic` encoder / Camera2 `HEIC`); if unsupported on device, confirm `HEIF` option is hidden/disabled cleanly.
  - If supported: capture `.heic` stills in portrait (`90°`) and landscape (`0°` / `270°`); verify files save to `Pictures/Shutterly`, render upright in Samsung Gallery, and generate valid HUD thumbnails.
- [ ] **User-Selectable Capture Resolution per Aspect Ratio:**
  - In `4:3`, switch between `4080×3060` (`12.48 MP`) and a lower tier (e.g., `1920×1440`) and verify saved image dimensions match.
  - In `16:9`, switch between `3840×2160` (`8.29 MP`) and `1920×1080` (`2.07 MP`) and verify saved dimensions match.
  - In `1:1`, switch between `3060×3060` (`9.36 MP`) and `1440×1440` (`2.07 MP`) and verify saved square dimensions match.
- [ ] **Bounded Burst Capture:**
  - Hold/trigger a full `JPEG` burst (e.g., `15–20` frames) while panning across a moving subject: verify live frame count badge increments smoothly, shutter feedback fires without UI freeze, and all frames save sequentially to `Pictures/Shutterly`.
  - Release/stop a burst early (after `3–5` frames): verify capture stops immediately, remaining in-flight saves drain without losing files, and the shutter button/preview returns cleanly to ready state (no stuck `CAPTURING` lock).
  - Run a short `RAW` or `JPEG+RAW` burst (`3–5` frames) and confirm bounded backpressure prevents OOM or camera session crashes.

---

## 3. Phase C — Native Monitoring Tools (Histogram, Focus Peaking & Zebras)
*(Checklist items to be added when Phase C is implemented)*

- [ ] Placeholder: Real-time 64-bin luminance/RGB histogram smoothness & accuracy.
- [ ] Placeholder: Focus peaking edge overlay responsiveness & auto-disable on ultrawide (`cameraId=2`).
- [ ] Placeholder: Zebra highlight exposure warning threshold (`90%–100%`) accuracy & `>= 30 FPS` preview check.

---

## 4. Phase D — Advanced Video, External Audio & Custom Presets
*(Checklist items to be added when Phase D is implemented)*

- [ ] Placeholder: Video resolution (`720p`/`1080p`/`4K`/`8K` if supported), FPS (`24`/`30`/`60`), stabilization, codec (`H.264`/`HEVC`), bitrate, and 10-bit HDR (`HLG`/`HDR10`).
- [ ] Placeholder: External USB-C / Bluetooth microphone detection, routing, and disconnect fallback.
- [ ] Placeholder: Custom Pro/Video preset save, load, rename, delete, and survival across app restarts.

---

## 5. Phase E — Pro Mode UI, Advanced Video Sheet & Metadata Inspector
*(Checklist items to be added when Phase E is implemented)*

- [ ] Placeholder: `Photo` / `Pro` / `Video` mode switching ergonomics, precision dials, and unsupported-control hiding.
- [ ] Placeholder: Metadata Inspector modal accuracy across `JPEG`, `RAW`, `JPEG+RAW`, and `HEIF` captures.
