# Automated AI Phase Code Review (`DeepSeek → Gemini`)

Shutterly uses an automated, bounded, read-only code-review gate between **OpenCode (DeepSeek)** as the implementer and **Google Antigravity CLI (`agy`, Gemini 4 Hydrogen at High reasoning effort)** as the independent verifier.

The objective is **specification compliance, correctness, and reliability**—not zero suggestions or subjective code-style alignment.

---

## 1. Prerequisites & Installation

Ensure the following tools are installed and available on `PATH`:

- **Git**
- **Node.js** `>= 22.11.0` (required by `package.json`)
- **Antigravity CLI (`agy`)**

Verify installation:

```sh
which agy && agy --help
node --version
```

---

## 2. Authenticating Antigravity CLI

`scripts/ai-review-phase.sh` uses your local Antigravity CLI session and never reads, embeds, or prints API keys or credentials.

1. Sign in interactively:
   ```sh
   agy login
   ```
2. Verify available models (the script queries `agy models` dynamically to resolve `Gemini 4 Hydrogen (High)`):
   ```sh
   agy models
   ```
   Expected output includes:
   ```text
   gemini-4-hydrogen-high    Gemini 4 Hydrogen (High)
   ```
3. Check remaining quota before running reviews:
   ```sh
   agy usage
   ```

---

## 3. Role Split & Read-Only Guarantee

- **DeepSeek (OpenCode):** Owns all code edits, deterministic test execution, fixes, and roadmap checklist updates.
- **Gemini (`agy`):** Runs strictly in headless read-only plan mode (`-p --mode plan`) with `--output-format json` and `--json-schema` enforcement. Its prompt forbids creating, editing, or deleting repository or artifact files.

---

## 4. Guardrails & Blocking Policy

| Guardrail | Rule |
| :--- | :--- |
| **Maximum review cycles** | **2 per phase** (`--round 1`, `--round 2` hard cap) |
| **Maximum fix attempts** | **2 per phase** |
| **Critical issues** | Always block approval; must be resolved |
| **High-severity issues** | Always block approval; must be resolved |
| **Medium issues** | Block only if they violate an explicit spec requirement or create a meaningful correctness, security, or reliability issue |
| **Low issues** | Non-blocking; recorded in the report only |
| **Informational / style** | Non-blocking; never block completion |
| **Repeated findings** | Fingerprinted & tracked; unchanged findings are not resubmitted |
| **Unresolved at Review 2** | Stop loop immediately, preserve changes, mark `needs_manual_review`, report to user |

### Finding Fingerprint & Duplicate Detection

Each finding is assigned a deterministic fingerprint derived from:

`severity + file + category + normalized_description`

The script maintains a persistent findings state file per phase at:

`docs/reviews/<spec-slug>-<phase-slug>-findings.json`

Across rounds:
- **Resolved:** Previously reported finding no longer appears in the next review (verified against updated file hashes and passing deterministic checks).
- **Unchanged (suppressed):** Same fingerprint reappears and the target file's content hash did not change since the prior round—suppressed from actionable fix requests so DeepSeek is not asked to repeatedly fix unchanged code.
- **New / Updated:** Different fingerprint (e.g., new defect or changed explanation)—recorded as a new finding within the strict 2-review ceiling.

---

## 5. Invoking the Review Runner Manually

Script: [`scripts/ai-review-phase.sh`](../scripts/ai-review-phase.sh)

### Examples

```sh
# Round 1: initial phase review against HEAD
./scripts/ai-review-phase.sh \
  --spec docs/roadmap/03-guided-photography.md \
  --phase "Phase E" \
  --base HEAD \
  --round 1

# Round 2: final re-review after fixing blocking findings
./scripts/ai-review-phase.sh \
  --spec docs/roadmap/03-guided-photography.md \
  --phase "Phase E" \
  --base HEAD \
  --round 2 \
  --verify-log /tmp/verify.log

# Dry-run: validate agy auth, model discovery, spec excerpt, and diff size without calling Gemini
./scripts/ai-review-phase.sh --dry-run --verify none --base HEAD
```

### Options

| Option | Default | Purpose |
| :--- | :--- | :--- |
| `--spec <path>` | Auto-detected from `docs/roadmap/README.md` | Target milestone spec file |
| `--phase <label>` | Auto-detected from spec checklist | Target phase heading (e.g. `"Phase E"`) |
| `--base <git-ref>` | `HEAD` | Baseline commit/ref or `A..B` range |
| `--staged` | `false` | Review staged changes only |
| `--round <1\|2>` | `1` | Review cycle (`1` = initial, `2` = final re-review; `>2` rejected) |
| `--verify <mode>` | `auto` | `auto`, `js`, `android`, `all`, or `none` |
| `--verify-log <path>` | unset | Reuse existing deterministic verification output |
| `--model <name-or-id>` | `"Gemini 4 Hydrogen (High)"` | Model filter validated via `agy models` |
| `--effort <level>` | `high` | Reasoning effort passed via `--effort` |
| `--timeout <duration>` | `180s` | Timeout passed via `--print-timeout` |
| `--max-diff-bytes <n>` | `120000` | Caps prompt diff payload to keep review phase-scoped |
| `--output <path>` | `docs/reviews/<spec>-<phase>-round<N>-<ts>.md` | Persistent Markdown report path |
| `--json` | `false` | Emit structured JSON result to stdout |
| `--fail-on-findings` | `false` | Exit `10` when `PHASE_STATUS != approved` |
| `--dry-run` | `false` | Validate CLI, model, spec, and diff without calling `agy -p` |
| `--reset-phase-state` | `false` | Clear persistent findings/cycle state for a fresh manual re-run |

---

## 6. Automatic Workflow & Termination

Defined in [`GEMINI.md`](../GEMINI.md) (symlinked at [`AGENTS.md`](../AGENTS.md)):

1. DeepSeek completes the phase and runs deterministic verification (`npm run verify`, `cd android && ./gradlew testDebugUnitTest`, and `assembleDebug` when required).
2. DeepSeek invokes `./scripts/ai-review-phase.sh ... --round 1`.
3. Gemini evaluates the scoped diff against the active phase specification, `docs/ARCHITECTURE.md`, `docs/MODULE_BOUNDARIES.md`, directory instructions, explicit acceptance criteria, and deterministic verification results.
4. DeepSeek reads the returned findings from stdout and fixes all blocking defects (`critical`, `high`, blocking `medium`). Non-blocking `low`/`informational`/`style` items do not block approval.
5. DeepSeek re-runs deterministic verification and invokes `--round 2`.
6. **Approval:** If verification passes, zero unresolved blocking findings remain, and Gemini returns `status: "approved"`, the script sets `PHASE_STATUS: approved` and DeepSeek marks the phase complete.
7. **Limit Reached (`needs_manual_review`):** If blocking findings remain after Review 2, the script sets `PHASE_STATUS: needs_manual_review` and saves the final report. DeepSeek stops immediately, preserves all code changes, leaves the phase unchecked, and reports unresolved findings to the user.

---

## 7. Failure Handling & Troubleshooting

> **Note:** `PHASE_STATUS: needs_manual_review` is written to `docs/reviews/*-findings.json` only when Review Round 2 completes with unresolved blocking findings or failed verification. Operational failures (exit codes 2–6 below) exit non-zero without updating `findings.json`; the implementer must still stop immediately, preserve changes, leave the phase unchecked, and escalate to the user. Also ensure `--base` is scoped to the target phase so uncommitted earlier phases are not bundled into the review diff.

| Symptom / Exit Code | Cause | Resolution |
| :--- | :--- | :--- |
| Exit `2` (`not logged in` / `unauth`) | `agy` CLI missing or session expired | Stop immediately; run `agy login` interactively and confirm `agy models` succeeds |
| Exit `3` (`quota` / `429` / `capacity`) | Gemini quota or rate limit exhausted | Stop immediately; check `agy usage` and retry after quota resets |
| Exit `4` (`timed out`) | Review exceeded `--print-timeout` | Stop and report; narrow `--base` diff or raise `--timeout 300s` |
| Exit `5` (malformed JSON / CLI failure) | Invalid JSON from `agy` | Script performs **at most 1** controlled response-format retry within the same attempt; if still invalid, stops and reports |
| Exit `6` (model not found) | `Gemini 4 Hydrogen (High)` missing from `agy models` | Run `agy models` to verify available model IDs |
| Exit `7` (review cycle limit reached) | Phase already exhausted 2 reviews (`needs_manual_review`) | Do not retry automatically; inspect `docs/reviews/*-findings.json` and escalate to user |
