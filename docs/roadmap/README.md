# Shutterly Roadmap Specs

Sequential 24-week milestone index (details sourced from `docs/Shutterly plan.docx`). Execute one checklist item or tight group per session, update disk state, then `/clear`.

> **Mandatory Phase Completion Workflow:** Every phase must pass deterministic verification **and** the bounded read-only Gemini review gate (`./scripts/ai-review-phase.sh`, max 2 rounds/fix attempts) with `PHASE_STATUS: approved` before its checklist phase is marked `[x]` complete. See [`GEMINI.md`](../../GEMINI.md) and [`docs/AI_CODE_REVIEW.md`](../AI_CODE_REVIEW.md). Do not mark a phase complete, or start the next phase, without an approved review gate; escalate operational failures or unresolved blocking findings to the user.

**Active spec:** [03-guided-photography.md](./03-guided-photography.md) — M3 in progress, Phases A–E complete (Phase E approved via AI review Round 2), next up Phase F (S25 hardware endurance & acceptance verification).

| Spec | Milestone | Target Weeks | Status |
| :--- | :--- | :--- | :--- |
| [00-foundation.md](./00-foundation.md) | M0: Foundation & Technical Validation (S25 Diagnostics) | Week 1 | `done` |
| [01-camera-mvp.md](./01-camera-mvp.md) | M1: Camera Engine & Core Camera Experience | Weeks 2–5 | `done` |
| [02-pro-camera.md](./02-pro-camera.md) | M2: Pro Controls, RAW/DNG & Advanced Video | Weeks 6–8 | `done` |
| [03-guided-photography.md](./03-guided-photography.md) | M3: Clicked-Inspired Guided Photography & Auto-Capture | Weeks 9–12 | `in progress` (Phases A–E done, next: Phase F) |
| `04-gallery-editor.md` | M4: Gallery & Non-Destructive Editing Studio | Weeks 13–17 | `planned` |
| `05-ai-layer.md` | M5: Local AI Assistant & Cloud Generative Editing | Weeks 18–20 | `planned` |
| `06-qa-beta.md` | M6: Reliability, Profiling, Compatibility & Beta | Weeks 21–24 | `planned` |
