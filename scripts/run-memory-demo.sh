#!/usr/bin/env bash
#
# run-memory-demo.sh — orchestrate the cross-run GraphStore agent memory demo.
#
# Runs five separate JVMs (one per mode) to demonstrate bi-temporal recall
# across process boundaries:
#
#   reset → teach → contradict → recall-work → recall-at $T1
#
# Each mode is a complete `sbt examples/runMain` process. T1 is captured from
# `teach`'s stdout (the `T1=<iso-instant>` line) and passed to `recall-at`.
#
# Required environment variables (fail fast before any process starts):
#   GRAPHSTORE_NEO4J_URI          — Neo4j Bolt URI (e.g. bolt://localhost:7687)
#   GRAPHSTORE_NEO4J_USERNAME     — Neo4j username (e.g. neo4j)
#   GRAPHSTORE_NEO4J_PASSWORD     — Neo4j password
#   GRAPHSTORE_EMBEDDER_MODEL     — OpenAI embedder model (e.g. text-embedding-3-small)
#   GRAPHSTORE_EMBEDDER_DIMENSION — Embedder dimension (e.g. 1536)
#   GRAPHSTORE_EMBEDDER_API_KEY   — OpenAI API key (for the embedder)
#   OPENAI_API_KEY                — OpenAI API key (for extraction; may equal GRAPHSTORE_EMBEDDER_API_KEY)
#
# Optional environment variables:
#   LLM_MODEL                      — Chat model for extraction (default: gpt-4o-mini)
#   OPENAI_BASE_URL                — OpenAI-compatible base URL (default: https://api.openai.com/v1)
#   GRAPHSTORE_NEO4J_DATABASE      — Neo4j database name (default: neo4j)
#
# Exit codes:
#   0 — all modes succeeded, G1–G4 observable in stdout
#   1 — a required environment variable is missing (fail fast)
#   2 — an sbt run failed

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
MAIN_CLASS="io.gruggiero.graphstore.examples.CrossRunGraphMemoryExample"

# --- fail fast on missing environment variables ---

required_vars=(
  GRAPHSTORE_NEO4J_URI
  GRAPHSTORE_NEO4J_USERNAME
  GRAPHSTORE_NEO4J_PASSWORD
  GRAPHSTORE_EMBEDDER_MODEL
  GRAPHSTORE_EMBEDDER_DIMENSION
  GRAPHSTORE_EMBEDDER_API_KEY
  OPENAI_API_KEY
)

missing=()
for var in "${required_vars[@]}"; do
  if [[ -z "${!var:-}" ]]; then
    missing+=("$var")
  fi
done

if [[ ${#missing[@]} -gt 0 ]]; then
  echo "ERROR: missing required environment variables:" >&2
  for var in "${missing[@]}"; do
    echo "  - $var" >&2
  done
  echo "" >&2
  echo "Set them and retry. See README.md (Quickstart) for details." >&2
  exit 1
fi

# --- helper: run a mode in a separate sbt JVM ---
# Returns 0 on success, non-zero on failure. Does NOT call exit — the caller
# decides how to handle failure (so output redirection + error display work
# correctly with `set -e`).

run_mode() {
  local mode="$1"
  shift
  echo ""
  echo "============================================================"
  echo "  $mode $*"
  echo "============================================================"
  cd "$REPO_ROOT"
  # Use plain `sbt` (not `sbt --client`) so each mode starts a fresh sbt
  # instance that reads the current `Compile / run / fork := true` setting.
  # `--client` would connect to a long-running server that may have cached
  # the old `fork := false` setting, causing IOApp to run on a non-main
  # thread and warn about impaired resource cleanup.
  sbt "examples/runMain $MAIN_CLASS $mode $*"
}

# --- orchestrate: reset → teach → contradict → recall-work → recall-at $T1 ---

run_mode "reset" || {
  echo "ERROR: reset mode failed" >&2
  exit 2
}

# teach: run to a temp file so output is always visible even on failure
# (command substitution + `set -e` would silently kill the script if teach
# fails, hiding the error).
TEACH_LOG=$(mktemp)
trap 'rm -f "$TEACH_LOG"' EXIT
run_mode "teach" >"$TEACH_LOG" 2>&1 || {
  echo "ERROR: teach mode failed. Full output:" >&2
  cat "$TEACH_LOG" >&2
  exit 2
}
cat "$TEACH_LOG"
T1=$(grep -oP '\[teach\] T1=\K[0-9T:.-]+Z' "$TEACH_LOG" || true)

if [[ -z "$T1" ]]; then
  echo "ERROR: failed to capture T1 from teach output (see above)" >&2
  exit 2
fi

echo ""
echo "Captured T1=$T1"

run_mode "contradict" || { echo "ERROR: contradict mode failed" >&2; exit 2; }
run_mode "recall-work" || { echo "ERROR: recall-work mode failed" >&2; exit 2; }
run_mode "recall-at" "$T1" || { echo "ERROR: recall-at mode failed" >&2; exit 2; }

echo ""
echo "============================================================"
echo "  Demo complete."
echo "  Check the output above for G1–G4 observables:"
echo "    G1: [recall-work] hits contain Beta, not Acme"
echo "    G2: [contradict] edgesInvalidated >= 1"
echo "    G3: [recall-at] contains Acme at T1=$T1"
echo "    G4: [recall-work] context block non-empty and contains Beta"
echo "============================================================"
