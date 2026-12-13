# Module Boundaries

## 1. TypeScript (`src/`)
| Folder | Owns | Allowed Imports |
| :--- | :--- | :--- |
| `src/features/camera` | Camera & Pro mode screens, HUD, manual controls | `src/shared/*`, `src/native/*` |
| `src/features/guided` | Reference library, overlay controls, guidance cues, session compare | `src/shared/*`, `src/native/*` |
| `src/features/gallery` | Media grid, albums, favorites, EXIF viewer | `src/shared/*`, `src/native/*` |
| `src/features/editor` | Non-destructive adjustment UI, curves, presets/LUTs, AI edit triggers | `src/shared/*`, `src/native/*` |
| `src/features/settings` | Preferences, hardware capability summary, AI privacy/consent toggles | `src/shared/*`, `src/native/*` |
| `src/shared` | Design tokens, reusable UI primitives, navigation types, pure helpers | External libs only (no feature/native imports) |
| `src/native` | TurboModule specs (`Native*.ts`), Fabric component wrappers, native event types | `react-native`, `src/shared/*` (types only) |

**Prohibited in `src/`:**
- Deep imports across feature boundaries (`features/guided` importing from `features/camera/...`).
- Calling React Native `TurboModuleRegistry` or `requireNativeComponent` outside `src/native/`.

## 2. Kotlin (`android/app/src/main/java/com/shutterly/`)
| Package | Owns | May Depend On |
| :--- | :--- | :--- |
| `camera` | `CameraSessionManager`, CameraX/Camera2, capability matrix, capture/video | `media` (save hooks via interface) |
| `guided` | Pose/face/segmentation inference, matching, guidance, auto-capture trigger | `camera` (frame stream + capture trigger interface), `media` |
| `editor` | Edit recipes, OpenGL ES pipeline, DNG decoding, export | `media` |
| `ai` | LiteRT local inference, cloud AI client, consent/quota guards | `media`, `editor` (recipe/export interfaces) |
| `media` | DataStore JSON stores, MediaStore, EXIF, session storage (Room from M4) | Android SDK / Room / DataStore only |
| `bridge` | Thin TurboModules & Fabric view managers | Domain engines (`camera`, `guided`, `editor`, `ai`, `media`) |
| `di` | Hilt modules & scopes | All packages (wiring only) |

**Prohibited in `android/`:**
- Opening or closing camera hardware outside `com.shutterly.camera`.
- Putting domain/math/CV logic inside `com.shutterly.bridge`.
- Mutating original captured/imported media URIs in `editor/` or `ai/`.
