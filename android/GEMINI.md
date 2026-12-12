# Native Android / Kotlin Rules (`android/`)

Applies only when working inside `android/`.

## Package Structure (`com.shutterly`)
- `camera/` — `CameraSessionManager`, CameraX/Camera2 interop, lens/capability registry, capture & video pipelines.
- `guided/` — Reference feature extraction, MediaPipe Pose Landmarker, face detection, person segmentation, temporal smoothing, pose matching, auto-capture state machine.
- `editor/` — Non-destructive edit recipe engine, OpenGL ES renderer, RAW/DNG pipeline, full-res export.
- `media/` — MediaStore integration, Room entities/DAOs, EXIF preservation, capture session storage.
- `ai/` — On-device LiteRT helpers and cloud AI client contracts/consent gating.
- `bridge/` — Thin TurboModule / Fabric adapters translating between `src/native/` and Kotlin engines.
- `di/` — Hilt dependency wiring.

## Rules
- **Centralized camera ownership:** Never access `CameraManager` or CameraX `ProcessCameraProvider` outside `camera/`.
- **Thin bridge:** `bridge/` contains zero business logic—only argument validation, thread marshaling, and delegation to domain engines.
- **Frame budget:** Keep preview >= 30 FPS and pose analysis at 15–30 FPS on background executors; drop stale frames (`STRATEGY_KEEP_ONLY_LATEST`) instead of queuing.
- **Offline core:** Core camera, guided pose matching, and standard editing must work with zero network access.
- **Never mutate originals:** Always write edited outputs and thumbnails to separate derived paths/URIs.
