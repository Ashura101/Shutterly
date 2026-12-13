# Shutterly — Project Rules

Native Android camera, Clicked-inspired guided photography, non-destructive editing, and AI app.
**UI:** React Native 0.89 (New Architecture, TypeScript) | **Core:** Kotlin (`com.shutterly`), CameraX/Camera2, MediaPipe/ML Kit, OpenGL ES | **Reference device:** Samsung Galaxy S25.

## Verification Commands
Run after any relevant code edit before finishing:
- **JS/TS:** `npm run verify` (`npm run typecheck && npm run lint && npm test -- --watchAll=false`)
- **Android Kotlin:** `cd android && ./gradlew testDebugUnitTest` (and `assembleDebug` when changing manifests, Gradle, or native bindings)

## Hard Rules
1. **Native vs. JS Split:** All camera lifecycle, frame analysis, CV pose/segmentation, and GPU rendering stay in Kotlin (`android/`). Never send raw camera frames across the JS bridge.
2. **Capture Reliability:** Camera preview and shutter capture must stay functional independently of JS UI stalls or crashes.
3. **Single Session Owner:** Only the native `camera` module may open, configure, or close camera devices (`CameraSessionManager`).
4. **Non-Destructive Media:** Never overwrite original captured/imported media files; edits are stored as recipes/history.
5. **Capability-Driven:** Detect hardware/camera capabilities at runtime; unsupported controls degrade or hide gracefully.
6. **Feature Isolation:** Follow `docs/MODULE_BOUNDARIES.md`. Features in `src/features/*` never import each other's internals; native calls go only through `src/native/`.
7. **1 Task = 1 Session:** Read the active spec in `docs/roadmap/` before coding, update its checklist/deviations on disk when done, and reset context between tasks.

## Reference Docs (Read On Demand)
- System map & boundaries: `docs/ARCHITECTURE.md`
- Allowed imports & native packages: `docs/MODULE_BOUNDARIES.md`
- Technical decisions (ADRs): `docs/DECISIONS.md`
- Active milestone checklists: `docs/roadmap/`

## User Shorthand Commands
- **`cpo` (Commit, Push & Open PR):** Stage and commit all current changes with a concise descriptive commit message, push the working branch to `origin` (branching from updated `origin/main` if currently on `main`), and open a GitHub PR targeting `main` via `gh pr create` (or report/update the existing open PR if one already exists for the branch).
