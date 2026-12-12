# Milestone 0: Project Foundation & Technical Validation (`00-foundation.md`)

**Duration:** Week 1 | **Primary Device:** Samsung Galaxy S25 | **Priority:** Critical

## Objective
Establish the structured repository skeleton, deterministic verification gates, New Architecture Native ↔ JS bridge proof-of-concept, and real hardware capability validation on the Samsung Galaxy S25 before building production features.

## Contract & Scope
- **Allowed Paths:** `GEMINI.md`, `src/`, `android/`, `docs/`, `package.json`, `tsconfig.json`, `.eslintrc.js`, `App.tsx`, `__tests__/`
- **Verification Gates:**
  - `npm run typecheck && npm run lint && npm test -- --watchAll=false`
  - `cd android && ./gradlew testDebugUnitTest assembleDebug`
- **Output Artifact:** `docs/CAMERA_CAPABILITY_MATRIX.md` populated from live S25 diagnostics.

## Execution Checklist

### Phase A — Project Skeleton & Guardrails
- [x] Create hierarchical `GEMINI.md` rules (root, `src/`, `android/`)
- [x] Write `docs/ARCHITECTURE.md`, `docs/MODULE_BOUNDARIES.md`, `docs/DECISIONS.md`
- [x] Enforce strict TypeScript (`strict: true`, unused checks) and add `typecheck` / `verify` scripts in `package.json`
- [x] Scaffold feature-sliced `src/` and `com.shutterly.*` Kotlin package directories
- [x] Verify green baseline (`typecheck`, `lint`, `jest`, and Gradle `testDebugUnitTest`)

### Phase B — Native Bridge & Android Tooling Validation
- [ ] Configure Gradle dependencies & conventions (Kotlin stdlib/coroutines, CameraX, Camera2 interop, JUnit + MockK)
- [ ] Implement minimal New Architecture TurboModule ping (`NativeDiagnostics`) returning device/runtime metadata to TypeScript
- [ ] Implement minimal Fabric native preview container test (smoke-rendered from React Native)
- [ ] Add unit tests for native diagnostic mapper & TS bridge wrapper

### Phase C — Samsung Galaxy S25 Camera & CV Diagnostics
- [ ] Enumerate all logical & physical camera IDs via `CameraManager` / Camera2
- [ ] Inspect hardware levels, lens focal lengths, supported output sizes/formats, and manual sensor ranges (ISO, shutter, focus distance)
- [ ] Validate RAW/DNG capability (`REQUEST_AVAILABLE_CAPABILITIES_RAW`) and CameraX extensions availability
- [ ] Validate basic CameraX preview + single JPEG capture smoke test on S25
- [ ] Record findings and hardware constraints in `docs/CAMERA_CAPABILITY_MATRIX.md`

## Acceptance Criteria
1. App builds and launches cleanly on the Samsung Galaxy S25 (`newArchEnabled=true`).
2. Kotlin functionality is cleanly invoked from TypeScript via TurboModule.
3. All accessible logical/physical camera IDs and capabilities on the S25 are enumerated and documented.
4. A basic preview and capture smoke test succeeds with no unresolved architectural blockers.
