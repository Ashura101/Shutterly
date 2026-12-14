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

## Automated Phase Review Loop (DeepSeek → Gemini) — MANDATORY STANDARD WORKFLOW
> **This gate is mandatory for every roadmap phase from M3 Phase F onward (and any reworked phase).** It is part of the definition of done and must not be skipped or replaced by self-review. If a new session starts, re-read this section and `docs/AI_CODE_REVIEW.md` before marking any phase complete.

- **Role Split:** OpenCode (DeepSeek) owns implementation and edits. Antigravity CLI (`agy`, Gemini 4 Hydrogen at High effort) runs strictly **read-only** (`--mode plan`) via `./scripts/ai-review-phase.sh` as an independent verifier against the active phase spec, `docs/ARCHITECTURE.md`, `docs/MODULE_BOUNDARIES.md`, and deterministic test results—never modifying project files.
- **Strict Loop & Termination Guardrails:**
  - **Hard Limits:** Maximum **2 Gemini reviews** (`--round 1`, `--round 2`) and maximum **2 fix attempts** per phase. Never run a 3rd automated review or loop indefinitely.
  - **Blocking Policy:** `critical` and `high` findings always block approval. `medium` blocks only when it violates an explicit requirement or introduces a meaningful correctness, security, or reliability defect. `low`, `informational`, and `style` findings are recorded but **never** block approval.
  - **Duplicate & Fix Verification:** `./scripts/ai-review-phase.sh` fingerprints findings (`severity + file + category + normalized description`) in `docs/reviews/*-findings.json`, suppresses unchanged repeated findings, and verifies fixes against the updated diff and passing tests. Never treat a finding as resolved solely on self-report.
  - **Scoped Baseline Rule:** The review diff must cover only the target phase. Uncommitted earlier phases are included by `--base HEAD`; before running the gate, confirm the baseline is scoped correctly (earlier phases committed, or pass an explicit `<base>..<head>` range). If scope is ambiguous, stop and ask the user rather than silently reviewing a mixed diff.
  - **Workflow:**
    1. Complete the phase and run deterministic verification.
    2. Invoke `./scripts/ai-review-phase.sh --spec <spec> --phase "<Phase>" --base <baseline> --round 1`.
    3. Read the structured findings from stdout (also persisted under `docs/reviews/`).
    4. Fix actionable blocking defects (`critical`, `high`, blocking `medium`)—never silently dismiss disagreements. Also address low edge-case findings when straightforward.
    5. Re-run deterministic verification and invoke `--round 2`.
    6. **Approval Gate:** Mark the phase `[x]` complete **only** when deterministic verification passes, zero blocking findings remain, and the script outputs `PHASE_STATUS: approved`.
    7. **Escalation (`needs_manual_review`):** If blocking findings remain after Review 2, or on timeout, quota exhaustion, auth error, malformed JSON (after 1 controlled retry), or reviewer disagreement: **stop immediately**, preserve all code changes, keep the phase unchecked, present unresolved findings to the user, and do not proceed to the next phase.
  - **Exit Codes vs. `needs_manual_review`:** The script only writes `PHASE_STATUS: needs_manual_review` into `docs/reviews/*-findings.json` when Round 2 finishes with unresolved blocking findings or failed deterministic checks. Operational failures — auth (exit 2), quota (exit 3), timeout (exit 4), malformed JSON after one format retry (exit 5), missing model (exit 6) — exit non-zero **without updating** `findings.json`. Treat operational failures exactly as escalation: stop immediately, preserve changes, keep the phase unchecked, and report to the user.
- **Safety:** Preserve existing uncommitted user changes, never auto-commit or push, and never weaken sandbox/tool permissions.

## Reference Docs (Read On Demand)
- System map & boundaries: `docs/ARCHITECTURE.md`
- Allowed imports & native packages: `docs/MODULE_BOUNDARIES.md`
- Technical decisions (ADRs): `docs/DECISIONS.md`
- Active milestone checklists: `docs/roadmap/`
- Automated AI code review guide: `docs/AI_CODE_REVIEW.md`

## User Shorthand Commands
- **`cpo` (Commit, Push & Open PR):** Stage and commit all current changes with a concise descriptive commit message, push the working branch to `origin` (branching from updated `origin/main` if currently on `main`), and open a GitHub PR targeting `main` via `gh pr create` (or report/update the existing open PR if one already exists for the branch).
