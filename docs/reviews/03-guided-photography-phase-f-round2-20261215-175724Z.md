# AI Phase Review: Phase F — S25 Hardware Endurance & Acceptance Verification (Round 2/2)

- **Timestamp:** 2026-12-15T17:58:39.312Z
- **Spec:** `docs/roadmap/03-guided-photography.md`
- **Git Baseline:** `HEAD` (HEAD `3375063`)
- **Reviewer:** `gemini-4-hydrogen-high` (effort `high`, read-only `--mode plan`)
- **Phase Status:** **needs_manual_review** (model raw status=`changes_required`, verification_passed=true)
- **Counts:** critical=0, high=1, medium=1, low=1, informational=0, blocking=2
- **Findings State:** `docs/reviews/03-guided-photography-phase-f-findings.json`
- **Conversation ID:** `26d32b0a-0859-4126-a36d-0c7e58ab6dfc`

## Summary
Phase F cannot be approved yet: deterministic verification passes and the Round 2 person-cutout fix plus three S25 hardware checks are clean and verified, but two required S25 live-subject hardware checks (Airplane Mode >= 30 FPS live pose matching and stability-gated auto-capture duplicate/noise resistance) and the final spec/roadmap status updates remain unverified and unchecked.

## Spec Compliance
Partial for Phase F (S25 Hardware Endurance & Acceptance Verification). Deterministic verification gates pass and the Round 2 cutout fix in GuidedPersonMask.kt and MediaPipeReferenceFeatureExtractor.kt (preserving original reference RGB pixels with mask confidence alpha, resampling across mask/source dimensions, and snapshotting upright pixels before inference) complies with ARCHITECTURE.md and MODULE_BOUNDARIES.md with no code defects found. Three S25 hardware checks (reference import/cutout/immutability, overlay controls & rear/front switching, and multi-attempt session compare) are verified and recorded in docs/roadmap/03-guided-photography.md (lines 66, 67, 70) and docs/CAMERA_CAPABILITY_MATRIX.md (Section 10). However, Airplane Mode >= 30 FPS live pose matching (line 68), stability-gated auto-capture duplicate/noise verification (line 69), and final spec/roadmap completion updates (line 71 and docs/roadmap/README.md) remain incomplete.

## Verification Assessment
Deterministic verification passed (exit 0): npm run verify ran tsc --noEmit, eslint ., and 17 Jest suites / 85 tests passed; cd android && ./gradlew testDebugUnitTest assembleDebug succeeded with 44 suites / 236 tests (0 failures, 0 errors, 0 skipped) and built app-debug.apk. Partial S25 (SM-S931B) hardware checks for reference import/cutout, overlay controls/camera switching, and multi-attempt session compare are documented; live-subject Airplane Mode pose matching FPS and stability-latched auto-capture noise/duplicate checks have not yet been run on device.

## Deterministic Verification Output
```text
### Pre-collected Verification Log (`/private/var/folders/xn/8dr74svn72j27x22h2b_6n0h0000gn/T/opencode/phaseF-verify-round2.log`)
### JS/TS Verify (`npm run verify`) -> exit 0
> tsc --noEmit
> eslint .
Test Suites: 17 passed, 17 total
Tests:       85 passed, 85 total

### Android Unit Tests & Debug APK (`cd android && ./gradlew testDebugUnitTest assembleDebug`) -> exit 0
BUILD SUCCESSFUL
Test results: 44 suites, 236 tests, 0 failures, 0 errors, 0 skipped
APK: android/app/build/outputs/apk/debug/app-debug.apk assembled successfully
```

## Changed Files (7)
- `android/app/src/main/java/com/shutterly/guided/GuidedPersonMask.kt`
- `android/app/src/main/java/com/shutterly/guided/MediaPipeReferenceFeatureExtractor.kt`
- `docs/CAMERA_CAPABILITY_MATRIX.md`
- `docs/roadmap/03-guided-photography.md`
- `src/features/guided/__tests__/GuidedScreen.test.tsx`
- `src/features/guided/__tests__/OverlayControls.test.tsx`
- `android/app/src/test/java/com/shutterly/guided/PersonMaskPngWriterTest.kt`

## Findings

### 1. `F-5a5c1d2b268c` [high] (requirement, blocking=true, new) `docs/roadmap/03-guided-photography.md:65-69`
- **Description:** Two required Phase F Samsung Galaxy S25 (SM-S931B) hardware acceptance checks remain unverified on device and unchecked: live pose estimation & matching in Airplane Mode (>= 30 FPS preview, responsive guidance cues) and stability-gated auto-capture triggering without duplicate captures under noisy motion.
- **Evidence:** In docs/roadmap/03-guided-photography.md lines 65-69, the parent S25 verification item (line 65) and sub-items for Airplane Mode live pose matching (line 68) and auto-capture stability latching/duplicate suppression (line 69) remain unchecked ([ ]), noting they were not yet verified live on S25 because no live subject was available during the test session.
- **Suggested correction:** Run a live-subject pass on Samsung Galaxy S25 (SM-S931B) in Airplane Mode to verify >= 30 FPS preview with responsive pose guidance cues and reliable stability-gated auto-capture without duplicate triggers under noisy motion, record the measured results, and check off lines 65, 68, and 69.

### 2. `F-ea695395248a` [medium] (requirement, blocking=true, new) `docs/roadmap/03-guided-photography.md:71`
- **Description:** Final Phase F spec and roadmap completion updates remain open: docs/roadmap/03-guided-photography.md line 71 is unchecked and docs/roadmap/README.md still marks Milestone 3 as in progress pending Phase F.
- **Evidence:** docs/roadmap/03-guided-photography.md line 71 ([ ] Update this spec's checklist/deviations, CAMERA_CAPABILITY_MATRIX.md if any new constraints are found, and roadmap/README.md) is unchecked, and docs/roadmap/README.md lines 7 and 14 state 'next up Phase F' and 'in progress (Phases A–E done, next: Phase F)'.
- **Suggested correction:** Once the remaining S25 live-subject checks pass, record any new constraints in docs/CAMERA_CAPABILITY_MATRIX.md, mark line 71 complete in docs/roadmap/03-guided-photography.md, and update docs/roadmap/README.md to mark Milestone 3 done.

### 3. `F-df3c15adf118` [low] (requirement, blocking=false, unchanged_suppressed) `android/app/build.gradle:75-118`
- **Description:** Release ABI splits recommended for Phase F in the Phase B build size deviation note have not been configured in android/app/build.gradle; app-debug.apk remains 212 MB.
- **Evidence:** docs/roadmap/03-guided-photography.md line 94 notes 'Phase F should add release ABI splits (S25 is arm64-v8a) and re-check packaged size', while android/app/build.gradle lines 75-118 do not configure an abi block under splits and line 64 reports app-debug.apk at 212 MB.
- **Suggested correction:** Add release ABI splits (including arm64-v8a) in android/app/build.gradle if targeting release packaging in Phase F, and record the resulting release APK size in docs/roadmap/03-guided-photography.md.

## Resolved From Earlier Rounds
- `F-957b47a44c21` [high] `docs/roadmap/03-guided-photography.md:65-70` — Phase F Samsung Galaxy S25 (SM-S931B) hardware endurance and acceptance verification has not been performed. None of the five required on-device acceptance checks (reference import/cutout/original immutability, overlay transforms & front/rear switching, Airplane Mode >= 30 FPS live pose matching, auto-capture stability latching without duplicate captures & manual override, and multi-attempt session side-by-side comparison) are completed or evidenced. (verified_by_diff=true)
- `F-c910ee174838` [medium] `docs/roadmap/03-guided-photography.md:71` — Phase F checklist/deviations and roadmap status updates are incomplete. docs/roadmap/03-guided-photography.md line 71 remains unchecked and docs/roadmap/README.md still lists Milestone 3 as in progress with Phase F pending. (verified_by_diff=true)

## Manual Review Required
Reached the hard limit of 2 review cycles. Automated loop stopped; all implementation changes are preserved.
