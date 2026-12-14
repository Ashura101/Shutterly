# Shutterly

Native Android camera, Clicked-inspired guided photography, non-destructive editing, and AI photography app built with **React Native 0.89 (New Architecture, TypeScript)** and **Kotlin** (`CameraX` + `Camera2` interop).

**Reference Device:** Samsung Galaxy S25 (`SM-S931B`, Android SDK `36`)

---

## Project Status

| Milestone | Scope | Status | Spec |
| :--- | :--- | :--- | :--- |
| **M0** | Foundation, New Architecture Bridge & S25 Diagnostics | Done | [docs/roadmap/00-foundation.md](docs/roadmap/00-foundation.md) |
| **M1** | Camera Engine, MediaStore/EXIF Storage & Core Camera UI | Phases A–F Complete | [docs/roadmap/01-camera-mvp.md](docs/roadmap/01-camera-mvp.md) |
| **M2** | Pro Controls, RAW/DNG & Advanced Video | Complete | [docs/roadmap/02-pro-camera.md](docs/roadmap/02-pro-camera.md) |
| **M3** | Clicked-Inspired Guided Photography & Auto-Capture | Phases A–E Complete, Phase E AI-review approved (next: Phase F S25 verification) | [docs/roadmap/03-guided-photography.md](docs/roadmap/03-guided-photography.md) |
| **M4–M6** | Non-Destructive Editor, AI & Beta | Planned | [docs/roadmap/README.md](docs/roadmap/README.md) |

### What's Implemented (M0 + M1)
- **Native Camera Engine (`com.shutterly.camera`):** Thread-safe `CameraSessionManager` state machine (`Idle` → `Opening` → `Previewing` → `Capturing` / `Recording` / `Recovering` / `Error`), runtime `CameraCapabilityRegistry`, CameraX + Camera2 interop (`Preview`, `ImageCapture`, `VideoCapture` with stream-combination fallback), and foreground/background/error lifecycle recovery.
- **Camera Controls & Telemetry:**
  - Logical/lens presets (`0.6×`, `1×`, `3×` rear; `1×` front) and pinch-to-zoom clamped to hardware `zoomRatioRange`
  - Tap-to-focus & AE/AWB metering via `PreviewView.meteringPointFactory`, with graceful fixed-focus (`AE • FIXED`) fallback on the S25 ultrawide lens
  - Inline exposure compensation (EV) slider, flash/torch modes (`OFF`, `AUTO`, `ON`, `TORCH`), and throttled native-to-JS bridge events
- **Photo & Video Persistence (`com.shutterly.media`):**
  - JPEG capture (`4:3`, `16:9`, `1:1` aspect crop) saved to `MediaStore.Images` (`Pictures/Shutterly`) with EXIF preservation (`ExifMetadataPreserver`) and thumbnail generation
  - MP4 video recording (`start`, `pause`, `resume`, `stop`) saved to `MediaStore.Video` (`Movies/Shutterly`), with `RECORD_AUDIO` runtime permission and silent-video fallback when microphone access is denied
  - Persisted camera preferences via AndroidX `DataStore`
- **Primary Camera HUD (`src/features/camera`, `src/shared`):**
  - Full-screen `CameraPreviewContainer` (Fabric `PreviewView`), rotation-aware HUD icons driven by `DeviceOrientationMonitor`, `3×3` composition grid, horizon level overlay, `3s`/`10s` shutter timer, latest-capture preview modal, runtime permission fallback UI, and M0 hardware diagnostics modal

---

## Architecture

Shutterly keeps **all** camera hardware ownership, frame analysis, CV inference, GPU rendering, and storage in Kotlin, while React Native handles HUD state and controls over typed TurboModules and Fabric components:

```text
React Native UI (src/features/*, src/shared/)
        │  typed calls + throttled JSI events
        ▼
Native Bridge (src/native/  <-->  com.shutterly.bridge)
        │
        ├── com.shutterly.camera   (CameraSessionManager, CameraX/Camera2, capabilities)
        ├── com.shutterly.media    (MediaStore, EXIF, thumbnails, DataStore)
        ├── com.shutterly.guided   (M3: Pose/segmentation & auto-capture — scaffolded)
        ├── com.shutterly.editor   (M4: OpenGL ES & edit recipes — scaffolded)
        └── com.shutterly.ai       (M5: Local LiteRT & cloud AI — scaffolded)
```

### Key Guardrails
- **Single Camera Session Owner:** Only `com.shutterly.camera` (`CameraSessionManager`) opens, configures, or closes camera devices.
- **Native-Only Frame Path:** Raw camera frames never cross the JS bridge; preview and capture remain functional independently of JS UI stalls.
- **Non-Destructive Media:** Captured/imported media files are never overwritten; edits will be stored as non-destructive recipes.
- **Strict Feature Isolation:** Features in `src/features/*` import only from `src/shared/` and `src/native/`. See [docs/MODULE_BOUNDARIES.md](docs/MODULE_BOUNDARIES.md).

---

## Tech Stack

- **UI / JS:** React `19.3.0`, React Native `0.89.0` (`newArchEnabled=true`), TypeScript (strict), Jest, ESLint
- **Android / Native:** Kotlin `2.3.21`, CameraX `1.5.2` (`core`, `camera2`, `lifecycle`, `video`, `view`, `extensions`), AndroidX `exifinterface` `1.4.1`, `datastore-preferences` `1.1.4`, `core-splashscreen` `1.0.1`
- **Android SDK:** `minSdk 24`, `compileSdk 37`, `targetSdk 37`, Java `17`
- **Node:** `>= 22.11.0`

---

## Getting Started

### 1. Install Dependencies
```sh
npm install
```

### 2. Start Metro
```sh
npm start
```

### 3. Build & Run on Android
Connect an Android device (or emulator) with USB/wireless debugging enabled, ensure Metro port forwarding is active, and launch the debug build:

```sh
adb reverse tcp:8081 tcp:8081
npm run android
```

Or build the APK directly with Gradle:

```sh
cd android && ./gradlew assembleDebug
```

---

## Verification Gates

> **Standard Workflow:** Every roadmap phase must pass deterministic verification and the bounded read-only Gemini review gate (`./scripts/ai-review-phase.sh`, max 2 rounds) with `PHASE_STATUS: approved` before the phase is marked complete. See `GEMINI.md` / `docs/AI_CODE_REVIEW.md`.

Run these checks before pushing changes or opening a PR:

```sh
# TypeScript, ESLint, and Jest unit tests
npm run verify

# Android JVM unit tests and debug APK assembly
cd android && ./gradlew testDebugUnitTest assembleDebug
```

---

## Documentation

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — System layers, subsystem ownership, and native frame data flows
- [docs/MODULE_BOUNDARIES.md](docs/MODULE_BOUNDARIES.md) — Allowed imports and package dependencies across `src/` and `android/`
- [docs/DECISIONS.md](docs/DECISIONS.md) — Architectural Decision Records (ADRs)
- [docs/CAMERA_CAPABILITY_MATRIX.md](docs/CAMERA_CAPABILITY_MATRIX.md) — Live Samsung Galaxy S25 (`SM-S931B`) hardware capabilities & M1 endurance notes
- [docs/roadmap/README.md](docs/roadmap/README.md) — Milestone index and checklist workflow
- [docs/AI_CODE_REVIEW.md](docs/AI_CODE_REVIEW.md) — Automated read-only Gemini phase review runner (`scripts/ai-review-phase.sh`) & DeepSeek → Gemini workflow
