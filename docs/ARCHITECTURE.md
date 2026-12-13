# Shutterly System Architecture

## 1. High-Level Layers
Shutterly separates presentation/state (React Native + TypeScript) from hardware, computer vision, GPU rendering, and storage (Kotlin):

```
React Native UI (src/features/*, src/shared/)
        │  typed calls + throttled events
        ▼
Native Bridge Contract (src/native/  <-->  com.shutterly.bridge)
        │
        ├── Camera Engine (com.shutterly.camera)       [CameraX + Camera2, Media3]
        ├── Guided Engine (com.shutterly.guided)       [MediaPipe Pose, ML Kit, Segmentation]
        ├── Editing Engine (com.shutterly.editor)      [OpenGL ES, Recipes, RAW/DNG]
        ├── AI Layer (com.shutterly.ai)                [LiteRT local + Provider-abstracted cloud]
        └── Media & Storage (com.shutterly.media)      [MediaStore, DataStore, EXIF]
```

## 2. Subsystem Responsibilities
- **Application Layer (`src/`):** Navigation, camera/pro HUD, guided overlay & alignment cues, gallery, non-destructive editor controls, settings, onboarding/permissions.
- **Camera Engine (`camera/`):** Centralized `CameraSessionManager`, logical/physical lens enumeration, runtime capability registry, preview surface, JPEG/RAW/HEIF capture, video recording, manual controls, error recovery.
- **Guided Photography Engine (`guided/`):** Offline reference photo analysis (pose landmarks + segmentation mask), live frame pose/face/segmentation inference, pose normalization, multi-factor similarity scoring, temporal smoothing, actionable guidance messages, stability-gated auto-capture.
- **Editing Engine (`editor/`):** Asset abstraction, JSON-serializable edit recipe & undo/redo stack, GPU preview graph (OpenGL ES), presets/LUTs, RAW/DNG development, high-resolution export.
- **AI Layer (`ai/`):** Offline composition/horizon/lighting suggestions; cloud generative editing behind explicit consent, quotas, and provider abstraction.
- **Media & Storage (`media/`):** MediaStore indexing, DataStore-backed stores (preferences, Pro presets, guided references/sessions as JSON), EXIF preservation, strict protection of original media. Room is reserved for M4/M5 relational indexing (albums, favorites, edit recipes) — see ADR-004.

## 3. Critical Data Flows
- **Live Camera & Guided Loop (Native-Only Frame Path):**
  1. `CameraSessionManager` streams preview directly to a native `PreviewView` / `Surface` exposed via Fabric.
  2. An `ImageAnalysis` / frame consumer (`STRATEGY_KEEP_ONLY_LATEST`) feeds `guided/` on a background executor at 15–30 FPS.
  3. `guided/` compares live landmarks against the cached reference signature and emits throttled guidance state (`GuidanceSnapshot`: score, cue type, countdown, auto-capture event) across `bridge/` to JS.
  4. When auto-capture latches, `guided/` triggers `CameraSessionManager.capture()` directly in Kotlin—never waiting on JS round-trips.
- **Non-Destructive Editing:**
  - Edits mutate an ordered `EditRecipe` persisted in Room; original files are read-only inputs to the GPU/export pipeline.

## 4. Initial Engineering Targets (Samsung Galaxy S25)
- Preview frame rate: >= 30 FPS
- Pose analysis rate: 15–30 FPS
- Offline availability: Full camera, guided photography, and core editing work without network access.
