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

## ADR-004: DataStore JSON for Guided References & Sessions (no Room in M3)
- **Status:** Accepted (Milestone 3, Phase A)
- **Context:** `com.shutterly.media` already persists preferences and Pro presets as DataStore JSON (`ProPresetsStore`, `CameraPreferencesStore`) with a pure-Kotlin codec and an injected `DataStore`, so JVM tests run without Robolectric. Guided references/sessions are bounded collections (tens of records) with no joins or ad-hoc queries; media bytes stay on disk via app-managed files. Room would add Room + KSP artifacts that must match Kotlin `2.3.21`, plus an `assembleDebug` gate, for no query benefit.
- **Decision:** Persist guided reference metadata and shooting sessions as schema-versioned JSON documents inside a single DataStore (`shutterly_guided_sessions`), while `GuidedReferenceStorage` owns the immutable reference copies/thumbnails under `filesDir/guided/references/<id>/`. Keep the `GuidedSessionRepository` interface storage-agnostic.
- **Consequences:** Phase A stays pure-JVM testable with zero Gradle churn; the repository can be re-backed by Room later without touching callers. If M4 gallery work needs relational queries, introduce Room there behind its own interface rather than retrofitting this store.
- **Supersedes:** none.

## ADR-005: Contract-First Reference Analysis (CV backend deferred to Phase B)
- **Status:** Accepted (Milestone 3, Phase A)
- **Context:** The spec's Phase A asks for reference signature extraction, but MediaPipe/ML Kit dependencies and bundled model assets belong to Phase B. Pulling them into Phase A would break the "no Gradle churn before the inference phase" boundary and force `assembleDebug` into a persistence-only task.
- **Decision:** Phase A delivers the persistence contract plus `ReferenceFeatureExtractor` (in `com.shutterly.guided`), a `PendingReferenceFeatureExtractor` that reports `UNSUPPORTED`, and `GuidedReferenceAnalyzer`, which classifies decode/extract outcomes into `ReferenceAnalysisState`. Phase B swaps in the MediaPipe/ML Kit extractor without changing the repository or the persisted schema.
- **Consequences:** References are importable now and remain re-analyzable; `UNSUPPORTED`/`PENDING` records must be re-run after Phase B lands. No placeholder is allowed to emit fake landmarks.
