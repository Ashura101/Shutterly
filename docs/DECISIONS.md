# Architectural Decision Records (ADRs)

Record major technical choices here when made or revised. Keep entries short: Context, Decision, Consequences.

---

## ADR-001: React Native New Architecture + Native Kotlin Engines
- **Status:** Accepted (Milestone 0 baseline)
- **Context:** Shutterly requires a flagship-grade UI alongside low-latency camera control, 15–30 FPS offline CV (MediaPipe/ML Kit), and OpenGL ES editing. Running frame loops or image math over a legacy JS bridge causes frame drops and shutter lag.
- **Decision:** Use React Native (`0.89.0`, `newArchEnabled=true`) with **TurboModules/JSI** and **Fabric Native Components** for the UI/native boundary, while keeping all camera lifecycle, CV inference, GPU rendering, and persistence in Kotlin (`com.shutterly.*`).
- **Consequences:** Native preview and auto-capture continue functioning even if JS stalls; `src/native/` and `com.shutterly.bridge` remain strict, typed thin adapters.

## ADR-002: Hybrid CameraX + Camera2 Ownership via `CameraSessionManager`
- **Status:** Accepted (Milestone 0 baseline)
- **Context:** CameraX simplifies lifecycle, preview, and video capture, while Camera2 (`camera2.interop`) is needed for fine-grained Samsung Galaxy S25 capabilities (physical lens IDs, manual ISO/shutter/focus, RAW/DNG streams, capability probing).
- **Decision:** Centralize all camera access inside `com.shutterly.camera.CameraSessionManager`, starting with CameraX and selectively layering Camera2 interop/capture paths where CameraX lacks coverage.
- **Consequences:** No other module may touch `CameraManager` or `ProcessCameraProvider`; all hardware capabilities are probed at runtime and recorded in a capability registry.

## ADR-003: Feature-Sliced JS Structure & Disk-Backed Spec Workflow
- **Status:** Accepted (Milestone 0 baseline)
- **Context:** Long multi-domain sessions degrade context efficiency and risk cross-module coupling.
- **Decision:** Organize `src/` by business feature (`src/features/*`) and track each milestone/sub-task as checklist specs in `docs/roadmap/`, verified by deterministic checks (`tsc`, `eslint`, `jest`, Gradle tests).
- **Consequences:** Tasks stay bounded to 1 task = 1 session with clean `/clear` boundaries between completed checklist items.
