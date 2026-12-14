#!/usr/bin/env bash
set -euo pipefail

# Automated, bounded, read-only Gemini 4 Hydrogen code review runner for Shutterly.
#
# Guardrails enforced:
# - Maximum 2 Gemini reviews and 2 correction rounds per phase (hard cap: --round <= 2).
# - Read-only invocation via `agy -p --mode plan` with `--output-format json` and `--json-schema`.
# - Severity-based blocking policy:
#     * critical / high: always blocking
#     * medium: blocking only if requirement/correctness/security/reliability defect
#     * low / informational / style: never blocking
# - Deterministic finding fingerprinting (`severity + file + category + normalized_description`)
#   and duplicate detection persisted in `docs/reviews/<spec>-<phase>-findings.json`.
# - Unchanged repeated findings are suppressed from resubmission; fixes are verified against
#   file hashes and deterministic verification pass results.
# - On Review 2 with remaining blocking issues: stops loop, saves report, preserves code,
#   marks `needs_manual_review`, and reports unresolved findings to the user.
# - At most 1 controlled retry on malformed JSON; immediate stop on auth/quota/timeout.

SCRIPT_NAME="$(basename "$0")"
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

MAX_REVIEW_CYCLES=2

SPEC_PATH=""
PHASE_LABEL=""
BASE_REF="HEAD"
STAGED_ONLY=false
ROUND=1
VERIFY_MODE="auto"
VERIFY_LOG_PATH=""
MODEL_FILTER="Gemini 4 Hydrogen (High)"
EFFORT="high"
TIMEOUT_DURATION="180s"
MAX_DIFF_BYTES=120000
OUTPUT_PATH=""
JSON_STDOUT=false
FAIL_ON_FINDINGS=false
DRY_RUN=false
RESET_PHASE_STATE=false

usage() {
  cat <<EOF
Usage: $SCRIPT_NAME [options]

Run a bounded, read-only Gemini phase review against Shutterly's spec and architecture.

Options:
  --spec <path>          Active phase spec path (default: auto-detected from docs/roadmap/README.md)
  --phase <label>        Phase heading or identifier, e.g. "Phase E" (default: auto-detected from spec)
  --base <git-ref>       Git baseline ref or A..B range (default: HEAD)
  --staged               Review staged changes only (cannot combine with --base)
  --round <1|2>          Review cycle: 1 = initial, 2 = final re-review (hard max: $MAX_REVIEW_CYCLES)
  --verify <mode>        Verification mode: auto | js | android | all | none (default: auto)
  --verify-log <path>    Use a pre-collected verification output log (must include exit status)
  --model <name-or-id>   Model display name or ID validated via 'agy models' (default: "$MODEL_FILTER")
  --effort <level>       Reasoning effort: low | medium | high | xhigh (default: "$EFFORT")
  --timeout <duration>   Timeout passed to 'agy --print-timeout' (default: "$TIMEOUT_DURATION")
  --max-diff-bytes <n>   Maximum diff payload bytes sent in prompt (default: $MAX_DIFF_BYTES)
  --output <path>        Custom Markdown report path under docs/reviews/
  --json                 Print structured JSON result to stdout
  --fail-on-findings     Exit with code 10 when PHASE_STATUS != approved
  --dry-run              Validate CLI, model, spec, diff, and checks without invoking 'agy -p'
  --reset-phase-state    Reset saved findings state for this spec/phase before running Round 1
  -h, --help             Show this help message

Exit codes:
  0   Review completed and processed (or dry-run passed)
  1   Invalid arguments or missing project files
  2   Antigravity CLI missing or unauthenticated
  3   Quota or rate-limit exhausted
  4   Review timed out
  5   CLI execution failure or malformed JSON response (after max 1 format retry)
  6   Requested model not available in 'agy models'
  7   Review cycle limit ($MAX_REVIEW_CYCLES) reached or phase already needs_manual_review
  10  Unapproved review (only when --fail-on-findings is set)
EOF
}

log_err() {
  printf '[ai-review] ERROR: %s\n' "$*" >&2
}

log_info() {
  printf '[ai-review] %s\n' "$*" >&2
}

redact_secrets() {
  sed -E \
    -e 's/(Bearer[[:space:]]+)[A-Za-z0-9._-]+/\1[REDACTED]/gi' \
    -e 's/(AIza[0-9A-Za-z_-]{16,})/[REDACTED]/g' \
    -e 's/(sk-[A-Za-z0-9]{16,})/[REDACTED]/g' \
    -e 's/(ghp_[A-Za-z0-9]{16,})/[REDACTED]/g' \
    -e 's/([A-Za-z0-9_]*(API_KEY|TOKEN|SECRET|PASSWORD|CREDENTIAL)[A-Za-z0-9_]*[[:space:]]*=[[:space:]]*)[^[:space:]]+/\1[REDACTED]/gi'
}

BASE_EXPLICIT=false
while [[ $# -gt 0 ]]; do
  case "$1" in
    --spec)
      [[ $# -ge 2 ]] || { log_err "--spec requires a path"; exit 1; }
      SPEC_PATH="$2"; shift 2 ;;
    --phase)
      [[ $# -ge 2 ]] || { log_err "--phase requires a label"; exit 1; }
      PHASE_LABEL="$2"; shift 2 ;;
    --base)
      [[ $# -ge 2 ]] || { log_err "--base requires a git ref"; exit 1; }
      BASE_REF="$2"; BASE_EXPLICIT=true; shift 2 ;;
    --staged)
      STAGED_ONLY=true; shift ;;
    --round)
      [[ $# -ge 2 ]] || { log_err "--round requires an integer"; exit 1; }
      ROUND="$2"; shift 2 ;;
    --verify)
      [[ $# -ge 2 ]] || { log_err "--verify requires a mode"; exit 1; }
      VERIFY_MODE="$2"; shift 2 ;;
    --verify-log)
      [[ $# -ge 2 ]] || { log_err "--verify-log requires a file path"; exit 1; }
      VERIFY_LOG_PATH="$2"; shift 2 ;;
    --model)
      [[ $# -ge 2 ]] || { log_err "--model requires a model name or ID"; exit 1; }
      MODEL_FILTER="$2"; shift 2 ;;
    --effort)
      [[ $# -ge 2 ]] || { log_err "--effort requires an effort level"; exit 1; }
      EFFORT="$2"; shift 2 ;;
    --timeout)
      [[ $# -ge 2 ]] || { log_err "--timeout requires a duration"; exit 1; }
      TIMEOUT_DURATION="$2"; shift 2 ;;
    --max-diff-bytes)
      [[ $# -ge 2 ]] || { log_err "--max-diff-bytes requires an integer"; exit 1; }
      MAX_DIFF_BYTES="$2"; shift 2 ;;
    --output)
      [[ $# -ge 2 ]] || { log_err "--output requires a file path"; exit 1; }
      OUTPUT_PATH="$2"; shift 2 ;;
    --json)
      JSON_STDOUT=true; shift ;;
    --fail-on-findings)
      FAIL_ON_FINDINGS=true; shift ;;
    --dry-run)
      DRY_RUN=true; shift ;;
    --reset-phase-state)
      RESET_PHASE_STATE=true; shift ;;
    -h|--help)
      usage; exit 0 ;;
    *)
      log_err "Unknown option: $1"; usage >&2; exit 1 ;;
  esac
done

if [[ "$STAGED_ONLY" == true && "$BASE_EXPLICIT" == true ]]; then
  log_err "--staged cannot be combined with --base"
  exit 1
fi

if ! [[ "$ROUND" =~ ^[0-9]+$ ]] || [[ "$ROUND" -lt 1 ]]; then
  log_err "--round must be 1 or 2"
  exit 1
fi

if [[ "$ROUND" -gt "$MAX_REVIEW_CYCLES" ]]; then
  log_err "Review round $ROUND exceeds the hard limit of $MAX_REVIEW_CYCLES review cycles per phase. Stop, preserve changes, mark phase needs_manual_review, and report unresolved findings to the user."
  exit 7
fi

if [[ "$RESET_PHASE_STATE" == true && "$ROUND" -ne 1 ]]; then
  log_err "--reset-phase-state may only be used with --round 1"
  exit 1
fi

case "$VERIFY_MODE" in
  auto|js|android|all|none) ;;
  *) log_err "Invalid --verify mode: $VERIFY_MODE"; exit 1 ;;
esac

if ! [[ "$MAX_DIFF_BYTES" =~ ^[0-9]+$ ]] || [[ "$MAX_DIFF_BYTES" -lt 1024 ]]; then
  log_err "--max-diff-bytes must be an integer >= 1024"
  exit 1
fi

for cmd in git node agy; do
  if ! command -v "$cmd" >/dev/null 2>&1; then
    if [[ "$cmd" == "agy" ]]; then
      log_err "Antigravity CLI ('agy') not found on PATH. Install it and authenticate with 'agy login'."
      exit 2
    fi
    log_err "Required command '$cmd' not found on PATH."
    exit 1
  fi
done

TMP_DIR="$(mktemp -d "${TMPDIR:-/tmp}/shutterly-ai-review.XXXXXX")"
cleanup() {
  rm -rf "$TMP_DIR"
}
trap cleanup EXIT

# 1. Discover and validate exact model ID using `agy models`.
MODELS_RAW_FILE="$TMP_DIR/agy_models.txt"
set +e
agy models >"$MODELS_RAW_FILE" 2>&1
MODELS_EXIT=$?
set -e

MODELS_CLEAN="$(tr '\r' '\n' < "$MODELS_RAW_FILE" | sed -E $'s/\x1B\\[[0-9;?]*[ -/]*[@-~]//g')"
if [[ "$MODELS_EXIT" -ne 0 ]]; then
  SAFE_ERR="$(printf '%s\n' "$MODELS_CLEAN" | redact_secrets | tail -n 15)"
  if printf '%s\n' "$MODELS_CLEAN" | grep -qiE 'not logged in|login|unauth|credential|401'; then
    log_err "Antigravity CLI authentication failed. Run 'agy login' and retry."
    printf '%s\n' "$SAFE_ERR" >&2
    exit 2
  fi
  if printf '%s\n' "$MODELS_CLEAN" | grep -qiE 'quota|rate.?limit|exhausted|429|capacity'; then
    log_err "Antigravity CLI quota/rate-limit error while listing models. Check 'agy usage'."
    printf '%s\n' "$SAFE_ERR" >&2
    exit 3
  fi
  log_err "Failed to query 'agy models' (exit $MODELS_EXIT)."
  printf '%s\n' "$SAFE_ERR" >&2
  exit 2
fi

printf '%s\n' "$MODELS_CLEAN" > "$TMP_DIR/models_clean.txt"
RESOLVED_MODEL_ID="$(
  node -e '
    const fs = require("fs");
    const raw = fs.readFileSync(process.argv[1], "utf8");
    const target = process.argv[2].trim().toLowerCase();
    const lines = raw.split(/\r?\n/).map(l => l.trim()).filter(Boolean);
    const models = [];
    for (const line of lines) {
      if (line.includes("Fetching available models")) continue;
      const m = line.match(/^([a-zA-Z0-9._-]+)\s+(.+)$/);
      if (m) models.push({ id: m[1], label: m[2].trim() });
    }
    const exactId = models.find(m => m.id.toLowerCase() === target);
    const exactLabel = models.find(m => m.label.toLowerCase() === target);
    const partial = models.find(m => m.id.toLowerCase().includes(target) || m.label.toLowerCase().includes(target));
    const chosen = exactId || exactLabel || partial;
    if (!chosen) {
      process.stderr.write(models.map(m => `${m.id} (${m.label})`).join(", ") || "none");
      process.exit(1);
    }
    process.stdout.write(chosen.id);
  ' "$TMP_DIR/models_clean.txt" "$MODEL_FILTER" 2>"$TMP_DIR/model_err.txt" || true
)"

if [[ -z "$RESOLVED_MODEL_ID" ]]; then
  AVAIL="$(cat "$TMP_DIR/model_err.txt" 2>/dev/null || echo "none")"
  log_err "Model '$MODEL_FILTER' not found via 'agy models'. Available: $AVAIL"
  exit 6
fi

if ! [[ "$RESOLVED_MODEL_ID" =~ ^[a-zA-Z0-9._-]+$ ]]; then
  log_err "Discovered unexpected model identifier '$RESOLVED_MODEL_ID'."
  exit 6
fi
log_info "Validated model: $RESOLVED_MODEL_ID (effort=$EFFORT, round=$ROUND/$MAX_REVIEW_CYCLES)"

# 2. Identify active spec and phase.
if [[ -z "$SPEC_PATH" ]]; then
  if [[ -f "docs/roadmap/README.md" ]]; then
    SPEC_LINK="$(sed -nE 's/^\*\*Active spec:\*\* \[[^]]+\]\(([^)]+)\).*$/\1/p' docs/roadmap/README.md | head -n 1)"
    if [[ -n "$SPEC_LINK" ]]; then
      SPEC_LINK="${SPEC_LINK#./}"
      if [[ -f "docs/roadmap/$SPEC_LINK" ]]; then
        SPEC_PATH="docs/roadmap/$SPEC_LINK"
      elif [[ -f "$SPEC_LINK" ]]; then
        SPEC_PATH="$SPEC_LINK"
      fi
    fi
  fi
fi

if [[ -z "$SPEC_PATH" || ! -f "$SPEC_PATH" ]]; then
  log_err "Could not resolve active phase spec. Pass --spec <path>."
  exit 1
fi

SPEC_CONTEXT_JSON="$TMP_DIR/spec_context.json"
node -e '
  const fs = require("fs");
  const specPath = process.argv[1];
  const requestedPhase = process.argv[2];
  const text = fs.readFileSync(specPath, "utf8");
  const lines = text.split(/\r?\n/);

  const phases = [];
  for (let i = 0; i < lines.length; i++) {
    const m = lines[i].match(/^###\s+(Phase\s+[^\r\n]+)/i);
    if (m) {
      if (phases.length > 0) phases[phases.length - 1].end = i;
      phases.push({ heading: m[1].trim(), start: i, end: lines.length });
    }
  }
  if (phases.length > 0) {
    const last = phases[phases.length - 1];
    for (let i = last.start + 1; i < lines.length; i++) {
      if (/^##\s+/.test(lines[i]) || /^---\s*$/.test(lines[i])) {
        last.end = i;
        break;
      }
    }
  }

  let selected = null;
  if (requestedPhase) {
    const needle = requestedPhase.trim().toLowerCase();
    selected = phases.find(p => p.heading.toLowerCase() === needle)
      || phases.find(p => p.heading.toLowerCase().startsWith(needle))
      || phases.find(p => p.heading.toLowerCase().includes(needle))
      || (needle.length <= 2 ? phases.find(p => p.heading.toLowerCase().startsWith(`phase ${needle}`)) : null);
    if (!selected) {
      console.error(`Phase "${requestedPhase}" not found in ${specPath}`);
      process.exit(1);
    }
  } else {
    const withUnchecked = phases.find(p => lines.slice(p.start, p.end).some(l => /^\s*-\s+\[\s\]/.test(l)));
    const withChecked = [...phases].reverse().find(p => lines.slice(p.start, p.end).some(l => /^\s*-\s+\[[xX]\]/.test(l)));
    selected = withChecked && withUnchecked
      ? (() => {
          const uncheckedHasProgress = lines.slice(withUnchecked.start, withUnchecked.end).some(l => /^\s*-\s+\[[xX]\]/.test(l));
          return uncheckedHasProgress ? withUnchecked : withChecked;
        })()
      : (withUnchecked || withChecked || phases[0]);
  }

  const extractSection = (titleRegex) => {
    const idx = lines.findIndex(l => titleRegex.test(l));
    if (idx < 0) return "";
    let end = lines.length;
    for (let i = idx + 1; i < lines.length; i++) {
      if (/^##\s+/.test(lines[i]) || /^---\s*$/.test(lines[i])) {
        end = i;
        break;
      }
    }
    return lines.slice(idx, end).join("\n");
  };

  const titleLine = lines.find(l => /^#\s+/.test(l)) || specPath;
  const objective = extractSection(/^##\s+Objective/i);
  const contract = extractSection(/^##\s+Contract/i);
  const acceptance = extractSection(/^##\s+Acceptance Criteria/i);
  const phaseBody = selected ? lines.slice(selected.start, selected.end).join("\n") : "";
  const phaseShort = selected ? (selected.heading.match(/^Phase\s+[A-Za-z0-9_-]+/i)?.[0] || selected.heading) : "Phase";

  fs.writeFileSync(process.argv[3], JSON.stringify({
    title: titleLine,
    phaseHeading: selected ? selected.heading : "Unspecified Phase",
    phaseShort,
    excerpt: [titleLine, objective, contract, phaseBody, acceptance].filter(Boolean).join("\n\n")
  }));
' "$SPEC_PATH" "$PHASE_LABEL" "$SPEC_CONTEXT_JSON" || exit 1

PHASE_HEADING="$(node -e 'console.log(JSON.parse(require("fs").readFileSync(process.argv[1],"utf8")).phaseHeading)' "$SPEC_CONTEXT_JSON")"
PHASE_SHORT="$(node -e 'console.log(JSON.parse(require("fs").readFileSync(process.argv[1],"utf8")).phaseShort)' "$SPEC_CONTEXT_JSON")"
SPEC_SLUG="$(basename "$SPEC_PATH" .md | tr '[:upper:]' '[:lower:]' | sed -E 's/[^a-z0-9._-]+/-/g')"
PHASE_SLUG="$(printf '%s' "$PHASE_SHORT" | tr '[:upper:]' '[:lower:]' | sed -E 's/[^a-z0-9._-]+/-/g; s/^-+|-+$//g')"

mkdir -p docs/reviews
STATE_PATH="docs/reviews/${SPEC_SLUG}-${PHASE_SLUG}-findings.json"
if [[ "$RESET_PHASE_STATE" == true && -f "$STATE_PATH" && "$DRY_RUN" == false ]]; then
  rm -f "$STATE_PATH"
fi

# Enforce persistent cycle & escalation state before spending any tokens.
if [[ "$DRY_RUN" == false && -f "$STATE_PATH" ]]; then
  set +e
  node -e '
    const fs = require("fs");
    const state = JSON.parse(fs.readFileSync(process.argv[1], "utf8"));
    const requestedRound = Number(process.argv[2]);
    const maxCycles = Number(process.argv[3]);
    if (state.phaseStatus === "needs_manual_review") {
      console.error(`Phase is already marked needs_manual_review after ${state.reviewCount} review(s). Resolve manually or pass --reset-phase-state on Round 1.`);
      process.exit(7);
    }
    if (Number(state.reviewCount || 0) >= maxCycles) {
      console.error(`Maximum review count (${maxCycles}) already reached for this phase.`);
      process.exit(7);
    }
    if (requestedRound <= Number(state.reviewCount || 0)) {
      console.error(`Round ${requestedRound} was already executed (reviewCount=${state.reviewCount}). Expected round ${Number(state.reviewCount || 0) + 1}.`);
      process.exit(1);
    }
  ' "$STATE_PATH" "$ROUND" "$MAX_REVIEW_CYCLES"
  STATE_CHECK_EXIT=$?
  set -e
  if [[ "$STATE_CHECK_EXIT" -ne 0 ]]; then
    exit "$STATE_CHECK_EXIT"
  fi
fi

log_info "Spec: $SPEC_PATH | $PHASE_SHORT"

# 3. Collect scoped Git diff (excluding docs/reviews/ and binary noise).
DIFF_STAT=""
DIFF_BODY=""
CHANGED_FILES_LIST=""

if [[ "$STAGED_ONLY" == true ]]; then
  CHANGED_FILES_LIST="$(git diff --cached --name-only -- . ':!docs/reviews/**' || true)"
  DIFF_STAT="$(git diff --cached --stat -- . ':!docs/reviews/**' || true)"
  DIFF_BODY="$(git diff --cached --no-color -- . ':!docs/reviews/**' ':!*.task' ':!*.png' ':!*.jpg' ':!*.jpeg' ':!*.webp' || true)"
elif [[ "$BASE_REF" == *".."* ]]; then
  if ! git rev-parse --verify "${BASE_REF%%..*}" >/dev/null 2>&1 || ! git rev-parse --verify "${BASE_REF##*..}" >/dev/null 2>&1; then
    log_err "Invalid git revision range: $BASE_REF"
    exit 1
  fi
  CHANGED_FILES_LIST="$(git diff --name-only "$BASE_REF" -- . ':!docs/reviews/**' || true)"
  DIFF_STAT="$(git diff --stat "$BASE_REF" -- . ':!docs/reviews/**' || true)"
  DIFF_BODY="$(git diff --no-color "$BASE_REF" -- . ':!docs/reviews/**' ':!*.task' ':!*.png' ':!*.jpg' ':!*.jpeg' ':!*.webp' || true)"
else
  if ! git rev-parse --verify "$BASE_REF" >/dev/null 2>&1; then
    log_err "Invalid git baseline ref: $BASE_REF"
    exit 1
  fi
  TRACKED_CHANGED="$(git diff --name-only "$BASE_REF" -- . ':!docs/reviews/**' || true)"
  UNTRACKED_FILES="$(git ls-files --others --exclude-standard -- . ':!docs/reviews/**' || true)"
  CHANGED_FILES_LIST="$(printf '%s\n%s\n' "$TRACKED_CHANGED" "$UNTRACKED_FILES" | awk 'NF && !seen[$0]++')"
  DIFF_STAT="$(git diff --stat "$BASE_REF" -- . ':!docs/reviews/**' || true)"
  DIFF_BODY="$(git diff --no-color "$BASE_REF" -- . ':!docs/reviews/**' ':!*.task' ':!*.png' ':!*.jpg' ':!*.jpeg' ':!*.webp' || true)"

  if [[ -n "$UNTRACKED_FILES" ]]; then
    UNTRACKED_PATCH=""
    while IFS= read -r ufile; do
      [[ -z "$ufile" ]] && continue
      case "$ufile" in
        *.png|*.jpg|*.jpeg|*.webp|*.task|*.jar|*.so|*.apk|*.docx)
          UNTRACKED_PATCH+=$'\n'"[untracked binary/asset omitted: $ufile]"$'\n'
          continue ;;
      esac
      if [[ -f "$ufile" ]]; then
        PATCH_ONE="$(git diff --no-index --no-color /dev/null "$ufile" 2>/dev/null || true)"
        UNTRACKED_PATCH+="$PATCH_ONE"$'\n'
      fi
    done <<< "$UNTRACKED_FILES"
    if [[ -n "$UNTRACKED_PATCH" ]]; then
      DIFF_BODY+=$'\n'"# --- Untracked New Files ---"$'\n'"$UNTRACKED_PATCH"
    fi
  fi
fi

if [[ -z "${CHANGED_FILES_LIST//[$' \t\r\n']/}" ]]; then
  log_err "No changes found for baseline '$BASE_REF' (excluding docs/reviews/)."
  exit 1
fi

DIFF_BODY_FILE="$TMP_DIR/diff_body.txt"
printf '%s\n' "$DIFF_BODY" > "$DIFF_BODY_FILE"
DIFF_BYTES="$(wc -c < "$DIFF_BODY_FILE" | tr -d ' ')"
DIFF_TRUNCATED=false
if [[ "$DIFF_BYTES" -gt "$MAX_DIFF_BYTES" ]]; then
  DIFF_TRUNCATED=true
  node -e '
    const fs = require("fs");
    const file = process.argv[1];
    const maxBytes = Number(process.argv[2]);
    const totalBytes = Number(process.argv[3]);
    const buf = fs.readFileSync(file);
    const sliced = buf.subarray(0, maxBytes).toString("utf8");
    const note = `\n\n[Diff truncated at ${maxBytes} bytes of ${totalBytes} total. Inspect specific changed files above if needed.]\n`;
    fs.writeFileSync(file, sliced + note);
  ' "$DIFF_BODY_FILE" "$MAX_DIFF_BYTES" "$DIFF_BYTES"
fi

# Compute current file hashes for duplicate/resolution verification across rounds.
CHANGED_FILES_FILE="$TMP_DIR/changed_files.txt"
FILE_HASHES_JSON="$TMP_DIR/file_hashes.json"
printf '%s\n' "$CHANGED_FILES_LIST" > "$CHANGED_FILES_FILE"
node -e '
  const fs = require("fs");
  const crypto = require("crypto");
  const files = fs.readFileSync(process.argv[1], "utf8").split(/\r?\n/).map(s => s.trim()).filter(Boolean);
  const hashes = {};
  for (const f of files) {
    if (fs.existsSync(f) && fs.statSync(f).isFile()) {
      hashes[f] = crypto.createHash("sha256").update(fs.readFileSync(f)).digest("hex");
    } else {
      hashes[f] = "DELETED";
    }
  }
  fs.writeFileSync(process.argv[2], JSON.stringify(hashes, null, 2));
' "$CHANGED_FILES_FILE" "$FILE_HASHES_JSON"

# 4. Collect deterministic verification results (track explicit pass/fail).
VERIFY_SUMMARY_FILE="$TMP_DIR/verify_summary.txt"
: > "$VERIFY_SUMMARY_FILE"
VERIFY_SEQ=0
VERIFY_OVERALL_PASS=true
VERIFY_RAN_COUNT=0

run_verify_cmd() {
  local label="$1"
  local cmd="$2"
  VERIFY_SEQ=$((VERIFY_SEQ + 1))
  VERIFY_RAN_COUNT=$((VERIFY_RAN_COUNT + 1))
  local out_file="$TMP_DIR/verify_${VERIFY_SEQ}.log"
  log_info "Running deterministic verification: $cmd"
  set +e
  bash -c "$cmd" >"$out_file" 2>&1
  local rc=$?
  set -e
  if [[ "$rc" -ne 0 ]]; then
    VERIFY_OVERALL_PASS=false
  fi
  {
    printf '### %s (`%s`) -> exit %d\n' "$label" "$cmd" "$rc"
    if [[ "$rc" -eq 0 ]]; then
      tail -n 25 "$out_file" | redact_secrets
    else
      tail -n 80 "$out_file" | redact_secrets
    fi
    printf '\n'
  } >> "$VERIFY_SUMMARY_FILE"
  return 0
}

if [[ -n "$VERIFY_LOG_PATH" ]]; then
  if [[ ! -f "$VERIFY_LOG_PATH" ]]; then
    log_err "Verification log not found: $VERIFY_LOG_PATH"
    exit 1
  fi
  VERIFY_RAN_COUNT=1
  if grep -qiE 'exit [1-9]|FAIL[[:space:]]|FAILED|FAILURE:|BUILD FAILED|error TS' "$VERIFY_LOG_PATH"; then
    VERIFY_OVERALL_PASS=false
  fi
  {
    printf '### Pre-collected Verification Log (`%s`)\n' "$VERIFY_LOG_PATH"
    tail -n 120 "$VERIFY_LOG_PATH" | redact_secrets
    printf '\n'
  } >> "$VERIFY_SUMMARY_FILE"
else
  NEED_JS=false
  NEED_ANDROID=false
  NEED_ASSEMBLE=false

  case "$VERIFY_MODE" in
    all)
      NEED_JS=true; NEED_ANDROID=true ;;
    js)
      NEED_JS=true ;;
    android)
      NEED_ANDROID=true ;;
    auto)
      if printf '%s\n' "$CHANGED_FILES_LIST" | grep -qE '^(App\.tsx|index\.js|package\.json|tsconfig\.json|\.eslintrc\.js|src/|__tests__/)'; then
        NEED_JS=true
      fi
      if printf '%s\n' "$CHANGED_FILES_LIST" | grep -qE '^(android/|src/native/specs/)'; then
        NEED_ANDROID=true
      fi
      if printf '%s\n' "$CHANGED_FILES_LIST" | grep -qE '(AndroidManifest\.xml|build\.gradle|gradle\.properties|android/app/src/main/assets/|src/native/specs/)'; then
        NEED_ASSEMBLE=true
      fi ;;
    none) ;;
  esac

  if [[ "$NEED_JS" == true ]]; then
    run_verify_cmd "JS/TS Verify" "npm run verify"
  fi
  if [[ "$NEED_ANDROID" == true ]]; then
    if [[ "$NEED_ASSEMBLE" == true ]]; then
      run_verify_cmd "Android Unit Tests & Debug APK" "cd android && ./gradlew testDebugUnitTest assembleDebug"
    else
      run_verify_cmd "Android Unit Tests" "cd android && ./gradlew testDebugUnitTest"
    fi
  fi
  if [[ "$NEED_JS" == false && "$NEED_ANDROID" == false ]]; then
    if [[ "$VERIFY_MODE" == "none" ]]; then
      printf 'Verification skipped (mode=none).\n' >> "$VERIFY_SUMMARY_FILE"
    else
      printf 'Verification skipped (mode=%s; no JS/TS or Android source changes detected in baseline).\n' "$VERIFY_MODE" >> "$VERIFY_SUMMARY_FILE"
    fi
  fi
fi

# 5. Build strict JSON Schema and Prompt.
SCHEMA_FILE="$TMP_DIR/review_schema.json"
cat > "$SCHEMA_FILE" <<'EOF'
{
  "type": "object",
  "additionalProperties": false,
  "required": [
    "status",
    "summary",
    "spec_compliance",
    "verification_assessment",
    "findings"
  ],
  "properties": {
    "status": { "type": "string", "enum": ["approved", "changes_required"] },
    "summary": { "type": "string" },
    "spec_compliance": { "type": "string" },
    "verification_assessment": { "type": "string" },
    "findings": {
      "type": "array",
      "items": {
        "type": "object",
        "additionalProperties": false,
        "required": [
          "severity",
          "category",
          "file",
          "line",
          "description",
          "evidence",
          "blocking",
          "suggested_correction"
        ],
        "properties": {
          "severity": { "type": "string", "enum": ["critical", "high", "medium", "low", "informational"] },
          "category": {
            "type": "string",
            "enum": [
              "requirement",
              "correctness",
              "architecture",
              "edge_case",
              "security",
              "error_handling",
              "type_safety",
              "test_coverage",
              "regression",
              "style",
              "informational"
            ]
          },
          "file": { "type": "string" },
          "line": { "type": "string" },
          "description": { "type": "string" },
          "evidence": { "type": "string" },
          "blocking": { "type": "boolean" },
          "suggested_correction": { "type": "string" }
        }
      }
    }
  }
}
EOF

PROMPT_FILE="$TMP_DIR/prompt.txt"
DIFF_STAT_FILE="$TMP_DIR/diff_stat.txt"
printf '%s\n' "$DIFF_STAT" > "$DIFF_STAT_FILE"

node -e '
  const fs = require("fs");
  const spec = JSON.parse(fs.readFileSync(process.argv[1], "utf8"));
  const changedFiles = fs.readFileSync(process.argv[2], "utf8").trim();
  const diffStat = fs.readFileSync(process.argv[3], "utf8").trim();
  const diffBody = fs.readFileSync(process.argv[4], "utf8");
  const verifySummary = fs.readFileSync(process.argv[5], "utf8").trim();
  const round = process.argv[6];
  const baseRef = process.argv[7];
  const specPath = process.argv[8];
  const verifyPass = process.argv[9] === "true";

  const readOpt = (p) => fs.existsSync(p) ? fs.readFileSync(p, "utf8").trim() : "";
  const architectureDoc = readOpt("docs/ARCHITECTURE.md");
  const boundariesDoc = readOpt("docs/MODULE_BOUNDARIES.md");
  const rootRulesDoc = readOpt("GEMINI.md");

  const prompt = [
    `READ-ONLY SPECIFICATION CODE REVIEW (Review Cycle ${round} of 2).`,
    "",
    "STRICT REVIEWER RULES:",
    "- You are a strictly read-only independent reviewer. Do NOT edit, create, or delete any repository files, and do NOT write any plan or artifact files on disk.",
    "- Evaluate the implementation strictly against:",
    "  1. The active feature specification & acceptance criteria below.",
    "  2. docs/ARCHITECTURE.md and docs/MODULE_BOUNDARIES.md.",
    "  3. Applicable directory/project instructions (GEMINI.md / AGENTS.md).",
    "  4. Deterministic verification results below.",
    "- Do NOT impose unrelated personal stylistic preferences. If something is not required by the specification and does not represent a meaningful correctness, security, reliability, or architecture defect, it MUST NOT be a blocking finding.",
    "- Only read surrounding lines in the repository if needed to verify a specific line/symbol in the diff.",
    "",
    "SEVERITY & BLOCKING POLICY:",
    "- critical: Always blocking (blocking=true). Must be resolved.",
    "- high: Always blocking (blocking=true). Must be resolved.",
    "- medium: Blocking (blocking=true) ONLY when it violates an explicit spec requirement or introduces a meaningful correctness, security, or reliability issue. Otherwise non-blocking (blocking=false).",
    "- low: Non-blocking (blocking=false). Record only; never blocks approval.",
    "- informational / style: Non-blocking (blocking=false). Never blocks approval.",
    "- Set status=\"changes_required\" ONLY if deterministic verification failed OR at least one blocking finding (critical, high, or blocking medium) exists. Otherwise set status=\"approved\".",
    "- Return ONLY valid JSON matching the provided --json-schema.",
    "",
    "=== REVIEW CONTEXT ===",
    `Spec file: ${specPath}`,
    `Target phase: ${spec.phaseHeading}`,
    `Git baseline: ${baseRef}`,
    `Deterministic verification passed: ${verifyPass}`,
    "",
    "--- Active Phase Specification & Acceptance Criteria ---",
    spec.excerpt,
    "",
    architectureDoc ? `--- System Architecture (docs/ARCHITECTURE.md) ---\n${architectureDoc}\n` : "",
    boundariesDoc ? `--- Module Boundaries (docs/MODULE_BOUNDARIES.md) ---\n${boundariesDoc}\n` : "",
    rootRulesDoc ? `--- Project Instructions (GEMINI.md / AGENTS.md) ---\n${rootRulesDoc}\n` : "",
    "--- Deterministic Verification Results ---",
    verifySummary,
    "",
    "--- Changed Files ---",
    changedFiles,
    "",
    "--- Git Diff Stat ---",
    diffStat || "(untracked files only)",
    "",
    "--- Scoped Git Diff ---",
    diffBody
  ].join("\n");

  fs.writeFileSync(process.argv[10], prompt);
' "$SPEC_CONTEXT_JSON" "$CHANGED_FILES_FILE" "$DIFF_STAT_FILE" "$DIFF_BODY_FILE" "$VERIFY_SUMMARY_FILE" "$ROUND" "$BASE_REF" "$SPEC_PATH" "$VERIFY_OVERALL_PASS" "$PROMPT_FILE"

if [[ -z "$OUTPUT_PATH" ]]; then
  STAMP="$(date -u +%Y%m%d-%H%M%SZ)"
  OUTPUT_PATH="docs/reviews/${SPEC_SLUG}-${PHASE_SLUG}-round${ROUND}-${STAMP}.md"
fi

if [[ "$DRY_RUN" == true ]]; then
  PROMPT_BYTES="$(wc -c < "$PROMPT_FILE" | tr -d ' ')"
  printf 'DRY_RUN: OK\n'
  printf 'Model: %s (effort=%s, round=%s/%s)\n' "$RESOLVED_MODEL_ID" "$EFFORT" "$ROUND" "$MAX_REVIEW_CYCLES"
  printf 'Spec: %s (%s)\n' "$SPEC_PATH" "$PHASE_HEADING"
  printf 'Baseline: %s\n' "$BASE_REF"
  printf 'State file: %s\n' "$STATE_PATH"
  printf 'Diff bytes: %s (truncated=%s)\n' "$DIFF_BYTES" "$DIFF_TRUNCATED"
  printf 'Prompt bytes: %s\n' "$PROMPT_BYTES"
  printf 'Report path: %s\n' "$OUTPUT_PATH"
  printf 'Verification pass=%s summary:\n%s\n' "$VERIFY_OVERALL_PASS" "$(cat "$VERIFY_SUMMARY_FILE")"
  exit 0
fi

# 6. Invoke Antigravity CLI (with at most 1 controlled retry on malformed JSON only).
SCHEMA_STRING="$(tr -d '\n' < "$SCHEMA_FILE")"
PROMPT_CONTENT="$(cat "$PROMPT_FILE")"
AGY_OUT_FILE="$TMP_DIR/agy_out.json"
AGY_ERR_FILE="$TMP_DIR/agy_err.txt"
PARSED_JSON="$TMP_DIR/parsed_review.json"

invoke_agy_once() {
  local prompt_arg="$1"
  set +e
  agy \
    --output-format json \
    --mode plan \
    --model "$RESOLVED_MODEL_ID" \
    --effort "$EFFORT" \
    --print-timeout "$TIMEOUT_DURATION" \
    --json-schema "$SCHEMA_STRING" \
    -p "$prompt_arg" >"$AGY_OUT_FILE" 2>"$AGY_ERR_FILE"
  local rc=$?
  set -e

  local combined_err
  combined_err="$(cat "$AGY_ERR_FILE" "$AGY_OUT_FILE" 2>/dev/null | redact_secrets)"

  if [[ "$rc" -ne 0 ]]; then
    if [[ "$rc" -eq 124 ]] || printf '%s\n' "$combined_err" | grep -qiE 'timed? out|timeout|deadline exceeded'; then
      log_err "Gemini review timed out after $TIMEOUT_DURATION. Stop loop and report."
      exit 4
    fi
    if printf '%s\n' "$combined_err" | grep -qiE 'not logged in|login|unauth|credential|401'; then
      log_err "Antigravity CLI authentication failed. Run 'agy login' interactively."
      exit 2
    fi
    if printf '%s\n' "$combined_err" | grep -qiE 'quota|rate.?limit|resource.?exhausted|429|usage limit|capacity'; then
      log_err "Gemini quota or capacity exhausted. Stop loop, check 'agy usage', and report."
      exit 3
    fi
    log_err "Antigravity CLI failed with exit code $rc."
    printf '%s\n' "$combined_err" | tail -n 30 >&2
    exit 5
  fi
}

parse_and_validate_agy() {
  local rc=0
  node -e '
    const fs = require("fs");
    const rawOut = fs.readFileSync(process.argv[1], "utf8").trim();
    const outJsonPath = process.argv[2];

    let envelope = null;
    try {
      envelope = JSON.parse(rawOut);
    } catch {
      const jsonLine = rawOut.split(/\r?\n/).reverse().find(l => l.trim().startsWith("{") && l.trim().endsWith("}"));
      if (jsonLine) {
        try { envelope = JSON.parse(jsonLine); } catch {}
      }
    }
    if (!envelope || typeof envelope !== "object") {
      process.exit(5);
    }

    if (envelope.status && envelope.status !== "SUCCESS") {
      const msg = String(envelope.error || envelope.response || envelope.status);
      if (/quota|rate.?limit|exhausted|429|capacity/i.test(msg)) process.exit(3);
      if (/auth|login|unauth|401/i.test(msg)) process.exit(2);
      if (/timeout|timed out/i.test(msg)) process.exit(4);
      process.exit(5);
    }

    let review = envelope.structured_output;
    if (!review || typeof review !== "object") {
      const resp = typeof envelope.response === "string" ? envelope.response.trim() : "";
      const fenced = resp.match(/```json\s*([\s\S]*?)\s*```/i);
      const candidate = fenced ? fenced[1] : resp;
      try {
        review = JSON.parse(candidate);
      } catch {
        const start = candidate.indexOf("{");
        const end = candidate.lastIndexOf("}");
        if (start >= 0 && end > start) {
          try { review = JSON.parse(candidate.slice(start, end + 1)); } catch {}
        }
      }
    }

    if (!review || typeof review !== "object") {
      process.exit(5);
    }

    const validSeverities = new Set(["critical", "high", "medium", "low", "informational"]);
    const validCategories = new Set([
      "requirement", "correctness", "architecture", "edge_case", "security",
      "error_handling", "type_safety", "test_coverage", "regression", "style", "informational"
    ]);
    if ((review.status !== "approved" && review.status !== "changes_required") ||
        typeof review.summary !== "string" ||
        typeof review.spec_compliance !== "string" ||
        typeof review.verification_assessment !== "string" ||
        !Array.isArray(review.findings)) {
      process.exit(5);
    }

    for (const f of review.findings) {
      if (!f || typeof f !== "object" ||
          typeof f.severity !== "string" || !validSeverities.has(f.severity.toLowerCase()) ||
          typeof f.category !== "string" || !validCategories.has(f.category.toLowerCase()) ||
          typeof f.file !== "string" ||
          typeof f.line !== "string" ||
          typeof f.description !== "string" ||
          typeof f.evidence !== "string" ||
          typeof f.blocking !== "boolean" ||
          typeof f.suggested_correction !== "string") {
        process.exit(5);
      }
      f.severity = f.severity.toLowerCase();
      f.category = f.category.toLowerCase();
    }

    fs.writeFileSync(outJsonPath, JSON.stringify({
      meta: {
        conversation_id: envelope.conversation_id || null,
        duration_seconds: envelope.duration_seconds || null,
        usage: envelope.usage || null
      },
      review
    }, null, 2));
  ' "$AGY_OUT_FILE" "$PARSED_JSON" || rc=$?
  return "$rc"
}

log_info "Invoking agy ($RESOLVED_MODEL_ID, --mode plan, --effort $EFFORT, timeout=$TIMEOUT_DURATION)..."
invoke_agy_once "$PROMPT_CONTENT"

set +e
parse_and_validate_agy
PARSE_EXIT=$?
set -e

if [[ "$PARSE_EXIT" -eq 2 ]]; then log_err "Antigravity CLI authentication error."; exit 2; fi
if [[ "$PARSE_EXIT" -eq 3 ]]; then log_err "Gemini quota/capacity exhausted."; exit 3; fi
if [[ "$PARSE_EXIT" -eq 4 ]]; then log_err "Gemini review timed out."; exit 4; fi

if [[ "$PARSE_EXIT" -ne 0 ]]; then
  # Exactly 1 controlled response-format retry within the existing review attempt.
  log_info "Malformed/non-conforming JSON from agy; running single controlled format retry..."
  RAW_SNIPPET="$(head -c 6000 "$AGY_OUT_FILE" 2>/dev/null | redact_secrets || true)"
  RETRY_PROMPT="FORMAT CORRECTION ONLY (Read-Only). Your previous review output was not valid JSON matching the required schema. Do NOT read or modify any files. Re-emit your review strictly as valid JSON matching the --json-schema. Previous raw output excerpt:\n\n$RAW_SNIPPET"
  invoke_agy_once "$RETRY_PROMPT"

  set +e
  parse_and_validate_agy
  PARSE_EXIT=$?
  set -e

  if [[ "$PARSE_EXIT" -ne 0 ]]; then
    if [[ "$PARSE_EXIT" -eq 2 ]]; then log_err "Antigravity CLI authentication error."; exit 2; fi
    if [[ "$PARSE_EXIT" -eq 3 ]]; then log_err "Gemini quota/capacity exhausted."; exit 3; fi
    if [[ "$PARSE_EXIT" -eq 4 ]]; then log_err "Gemini review timed out."; exit 4; fi
    log_err "Invalid JSON persisted after controlled format retry. Stop loop and report."
    exit 5
  fi
fi

# 7. Apply deterministic blocking rules, fingerprinting, duplicate suppression, and termination policy.
GIT_HEAD_SHA="$(git rev-parse --short HEAD 2>/dev/null || echo "unknown")"
FINAL_OUT_JSON="$TMP_DIR/final_result.json"

REPORT_DIR="$(dirname "$OUTPUT_PATH")"
mkdir -p "$REPORT_DIR"

node -e '
  const fs = require("fs");
  const crypto = require("crypto");

  const parsed = JSON.parse(fs.readFileSync(process.argv[1], "utf8"));
  const fileHashes = JSON.parse(fs.readFileSync(process.argv[2], "utf8"));
  const verifySummary = fs.readFileSync(process.argv[3], "utf8").trim();
  const changedFiles = fs.readFileSync(process.argv[4], "utf8").trim().split(/\r?\n/).filter(Boolean);
  const meta = {
    specPath: process.argv[5],
    phaseHeading: process.argv[6],
    baseRef: process.argv[7],
    headSha: process.argv[8],
    modelId: process.argv[9],
    effort: process.argv[10],
    round: Number(process.argv[11]),
    maxCycles: Number(process.argv[12]),
    verifyPassed: process.argv[13] === "true",
    statePath: process.argv[14],
    reportPath: process.argv[15],
    jsonStdout: process.argv[16] === "true",
    timestamp: new Date().toISOString()
  };

  function normalizeDescription(text) {
    return String(text || "")
      .toLowerCase()
      .replace(/lines?\s+\d+(?:-\d+)?/g, "")
      .replace(/[^a-z0-9]+/g, " ")
      .trim();
  }

  function fingerprintOf(f) {
    const basis = [
      f.severity.toLowerCase(),
      f.file.trim(),
      f.category.toLowerCase(),
      normalizeDescription(f.description)
    ].join("|");
    return "F-" + crypto.createHash("sha256").update(basis).digest("hex").slice(0, 12);
  }

  function isBlockingByPolicy(f) {
    if (f.severity === "critical" || f.severity === "high") return true;
    if (f.severity === "low" || f.severity === "informational") return false;
    if (f.category === "style" || f.category === "informational") return false;
    // medium severity: blocking only if it affects requirements/correctness/security/reliability
    return Boolean(f.blocking);
  }

  // Load previous phase findings state if present.
  let state = {
    specPath: meta.specPath,
    phaseHeading: meta.phaseHeading,
    reviewCount: 0,
    fixAttempts: 0,
    phaseStatus: "in_review",
    lastFileHashes: {},
    findings: {}
  };
  if (fs.existsSync(meta.statePath)) {
    state = JSON.parse(fs.readFileSync(meta.statePath, "utf8"));
  }

  const prevHashes = state.lastFileHashes || {};
  const seenThisRound = new Set();
  const currentFindings = [];

  for (const raw of parsed.review.findings) {
    const fp = fingerprintOf(raw);
    const blocking = isBlockingByPolicy(raw);
    const prev = state.findings[fp];
    const fileChangedSincePrev = prev
      ? (prevHashes[raw.file] !== fileHashes[raw.file])
      : true;

    let disposition = "new";
    if (prev) {
      if (!fileChangedSincePrev) {
        disposition = "unchanged_suppressed";
      } else {
        disposition = "still_open_after_edit";
      }
    }

    seenThisRound.add(fp);
    const entry = {
      fingerprint: fp,
      severity: raw.severity,
      category: raw.category,
      file: raw.file,
      line: raw.line,
      description: raw.description,
      evidence: raw.evidence,
      blocking,
      suggested_correction: raw.suggested_correction,
      disposition,
      firstSeenRound: prev ? prev.firstSeenRound : meta.round,
      lastSeenRound: meta.round,
      status: disposition === "unchanged_suppressed" ? "unchanged_suppressed" : "open"
    };
    state.findings[fp] = entry;
    currentFindings.push(entry);
  }

  // Mark prior open findings absent in this round as resolved (only verified when file changed or re-evaluated cleanly).
  const resolvedFindings = [];
  for (const [fp, prev] of Object.entries(state.findings)) {
    if (!seenThisRound.has(fp) && prev.status !== "resolved") {
      const fileTouched = prevHashes[prev.file] !== fileHashes[prev.file];
      prev.status = "resolved";
      prev.resolvedInRound = meta.round;
      prev.verifiedByDiff = Boolean(fileTouched && meta.verifyPassed);
      resolvedFindings.push(prev);
    }
  }

  const unresolvedBlocking = currentFindings.filter(f => f.blocking);
  const actionableFindings = currentFindings.filter(f => f.disposition !== "unchanged_suppressed");
  const suppressedFindings = currentFindings.filter(f => f.disposition === "unchanged_suppressed");

  // Approval requirements: deterministic checks passed AND zero unresolved blocking findings.
  const canApprove = meta.verifyPassed && unresolvedBlocking.length === 0;
  let phaseStatus;
  if (canApprove) {
    phaseStatus = "approved";
  } else if (meta.round >= meta.maxCycles) {
    phaseStatus = "needs_manual_review";
  } else {
    phaseStatus = "changes_required";
  }

  state.reviewCount = meta.round;
  state.fixAttempts = Math.max(0, meta.round - 1);
  state.phaseStatus = phaseStatus;
  state.lastFileHashes = fileHashes;
  state.updatedAt = meta.timestamp;
  state.lastReportPath = meta.reportPath;
  fs.writeFileSync(meta.statePath, JSON.stringify(state, null, 2));

  const counts = { critical: 0, high: 0, medium: 0, low: 0, informational: 0, blocking: unresolvedBlocking.length };
  for (const f of currentFindings) counts[f.severity] = (counts[f.severity] || 0) + 1;

  const mdLines = [
    `# AI Phase Review: ${meta.phaseHeading} (Round ${meta.round}/${meta.maxCycles})`,
    "",
    `- **Timestamp:** ${meta.timestamp}`,
    `- **Spec:** \`${meta.specPath}\``,
    `- **Git Baseline:** \`${meta.baseRef}\` (HEAD \`${meta.headSha}\`)`,
    `- **Reviewer:** \`${meta.modelId}\` (effort \`${meta.effort}\`, read-only \`--mode plan\`)`,
    `- **Phase Status:** **${phaseStatus}** (model raw status=\`${parsed.review.status}\`, verification_passed=${meta.verifyPassed})`,
    `- **Counts:** critical=${counts.critical}, high=${counts.high}, medium=${counts.medium}, low=${counts.low}, informational=${counts.informational}, blocking=${counts.blocking}`,
    `- **Findings State:** \`${meta.statePath}\``,
    parsed.meta.conversation_id ? `- **Conversation ID:** \`${parsed.meta.conversation_id}\`` : "",
    "",
    "## Summary",
    parsed.review.summary,
    "",
    "## Spec Compliance",
    parsed.review.spec_compliance,
    "",
    "## Verification Assessment",
    parsed.review.verification_assessment,
    "",
    "## Deterministic Verification Output",
    "```text",
    verifySummary,
    "```",
    "",
    `## Changed Files (${changedFiles.length})`,
    ...changedFiles.map(f => `- \`${f}\``),
    "",
    "## Findings",
  ];

  if (currentFindings.length === 0) {
    mdLines.push("No issues found.");
  } else {
    currentFindings.forEach((f, idx) => {
      mdLines.push(
        "",
        `### ${idx + 1}. \`${f.fingerprint}\` [${f.severity}] (${f.category}, blocking=${f.blocking}, ${f.disposition}) \`${f.file}:${f.line}\``,
        `- **Description:** ${f.description}`,
        `- **Evidence:** ${f.evidence}`,
        `- **Suggested correction:** ${f.suggested_correction}`
      );
    });
  }

  if (resolvedFindings.length > 0) {
    mdLines.push("", "## Resolved From Earlier Rounds");
    resolvedFindings.forEach(f => {
      mdLines.push(`- \`${f.fingerprint}\` [${f.severity}] \`${f.file}:${f.line}\` — ${f.description} (verified_by_diff=${f.verifiedByDiff})`);
    });
  }

  if (phaseStatus === "needs_manual_review") {
    mdLines.push(
      "",
      "## Manual Review Required",
      `Reached the hard limit of ${meta.maxCycles} review cycles. Automated loop stopped; all implementation changes are preserved.`
    );
  }
  mdLines.push("");
  fs.writeFileSync(meta.reportPath, mdLines.join("\n"));

  const payload = {
    phase_status: phaseStatus,
    approved: phaseStatus === "approved",
    round: meta.round,
    max_cycles: meta.maxCycles,
    verify_passed: meta.verifyPassed,
    model: meta.modelId,
    effort: meta.effort,
    spec: meta.specPath,
    phase: meta.phaseHeading,
    state_path: meta.statePath,
    report_path: meta.reportPath,
    counts,
    summary: parsed.review.summary,
    spec_compliance: parsed.review.spec_compliance,
    verification_assessment: parsed.review.verification_assessment,
    actionable_findings: actionableFindings,
    suppressed_unchanged_findings: suppressedFindings,
    resolved_findings: resolvedFindings
  };
  fs.writeFileSync(process.argv[17], JSON.stringify(payload, null, 2));

  if (meta.jsonStdout) {
    process.stdout.write(JSON.stringify(payload, null, 2) + "\n");
  } else {
    const out = [
      `PHASE_STATUS: ${phaseStatus} (approved=${payload.approved})`,
      `MODEL: ${meta.modelId} (effort=${meta.effort}, round=${meta.round}/${meta.maxCycles})`,
      `SPEC: ${meta.specPath} — ${meta.phaseHeading}`,
      `VERIFY_PASSED: ${meta.verifyPassed}`,
      `COUNTS: critical=${counts.critical} high=${counts.high} medium=${counts.medium} low=${counts.low} informational=${counts.informational} blocking=${counts.blocking}`,
      `STATE: ${meta.statePath}`,
      `REPORT: ${meta.reportPath}`,
      "",
      `SUMMARY: ${parsed.review.summary}`,
      `SPEC_COMPLIANCE: ${parsed.review.spec_compliance}`,
      `VERIFICATION: ${parsed.review.verification_assessment}`,
      ""
    ];
    if (actionableFindings.length === 0) {
      out.push("ACTIONABLE_FINDINGS: None.");
    } else {
      out.push("ACTIONABLE_FINDINGS:");
      actionableFindings.forEach((f, idx) => {
        out.push(
          `  ${idx + 1}. ${f.fingerprint} [${f.severity}] [${f.category}] [blocking=${f.blocking}] [${f.disposition}] ${f.file}:${f.line}`,
          `     Description: ${f.description}`,
          `     Evidence: ${f.evidence}`,
          `     Fix: ${f.suggested_correction}`
        );
      });
    }
    if (suppressedFindings.length > 0) {
      out.push("", `SUPPRESSED_UNCHANGED_FINDINGS (${suppressedFindings.length} — not resubmitted):`);
      suppressedFindings.forEach(f => {
        out.push(`  - ${f.fingerprint} [${f.severity}] [blocking=${f.blocking}] ${f.file}:${f.line} — ${f.description}`);
      });
    }
    if (resolvedFindings.length > 0) {
      out.push("", `RESOLVED_FINDINGS (${resolvedFindings.length}):`);
      resolvedFindings.forEach(f => {
        out.push(`  - ${f.fingerprint} [${f.severity}] ${f.file}:${f.line} (verified_by_diff=${f.verifiedByDiff})`);
      });
    }
    if (phaseStatus === "needs_manual_review") {
      out.push(
        "",
        `LIMIT_REACHED: Stopped after ${meta.maxCycles} review cycles. Preserve code changes, keep phase unchecked, and escalate unresolved findings to the user.`
      );
    }
    process.stdout.write(out.join("\n") + "\n");
  }
' "$PARSED_JSON" "$FILE_HASHES_JSON" "$VERIFY_SUMMARY_FILE" "$CHANGED_FILES_FILE" "$SPEC_PATH" "$PHASE_HEADING" "$BASE_REF" "$GIT_HEAD_SHA" "$RESOLVED_MODEL_ID" "$EFFORT" "$ROUND" "$MAX_REVIEW_CYCLES" "$VERIFY_OVERALL_PASS" "$STATE_PATH" "$OUTPUT_PATH" "$JSON_STDOUT" "$FINAL_OUT_JSON"

if [[ "$FAIL_ON_FINDINGS" == true ]]; then
  APPROVED_FLAG="$(node -e 'console.log(JSON.parse(require("fs").readFileSync(process.argv[1],"utf8")).approved)' "$FINAL_OUT_JSON")"
  if [[ "$APPROVED_FLAG" != "true" ]]; then
    exit 10
  fi
fi
