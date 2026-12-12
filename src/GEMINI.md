# React Native / TypeScript Rules (`src/`)

Applies only when working in `src/` (and `App.tsx` / `__tests__/`).

## Directory Structure
- `src/features/<name>/` — Vertical feature slices (`camera`, `guided`, `gallery`, `editor`, `settings`). Keep components, hooks, state, and tests inside the feature folder.
- `src/shared/` — Cross-cutting UI primitives, theme, navigation types, formatting, and pure utilities.
- `src/native/` — Typed TurboModule specs, Fabric native view wrappers, and event subscriptions. The **only** layer that imports React Native native-module bindings.

## Rules
- **No cross-feature deep imports:** `src/features/A` may import from `src/shared/` or `src/native/`, never from `src/features/B/*`.
- **No heavy compute in JS:** Do not run pixel manipulation, pose math, or per-frame image decoding in TypeScript. Subscribe to throttled native guidance/status events.
- **Strict typing:** Zero `any` without a documented boundary reason; handle capability-unavailable states explicitly in UI components.
- **Check local docs:** If a feature folder has a `README.md`, read it before editing that feature.
