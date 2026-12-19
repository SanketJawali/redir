#!/usr/bin/env bash

set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd -- "$SCRIPT_DIR/.." && pwd)"
cd "$REPO_ROOT"

# Override these defaults by exporting variables before invoking this script.
BASE_URL=${BASE_URL:-}
TEST_EMAIL=${TEST_EMAIL:-load-test@redir.invalid}
TEST_PASSWORD=${TEST_PASSWORD:-}
TEST_USERNAME=${TEST_USERNAME:-Redir Load Test}
AUTH_TOKEN=${AUTH_TOKEN:-}
CODES_FILE=${CODES_FILE:-$SCRIPT_DIR/data/codes.json}
if [[ "$CODES_FILE" != /* ]]; then
  CODES_FILE="$REPO_ROOT/$CODES_FILE"
fi
SEED_COUNT=${SEED_COUNT:-10000}
SEED_CONCURRENCY=${SEED_CONCURRENCY:-20}
READ_RPS=${READ_RPS:-3000}
WRITE_RPS=${WRITE_RPS:-30}
STEADY_DURATION=${STEADY_DURATION:-2m}
HOT_TRAFFIC_RATIO=${HOT_TRAFFIC_RATIO:-0.8}
HOT_KEY_FRACTION=${HOT_KEY_FRACTION:-0.2}
MISS_RATIO=${MISS_RATIO:-0}

export BASE_URL TEST_EMAIL TEST_PASSWORD TEST_USERNAME AUTH_TOKEN CODES_FILE
export SEED_COUNT SEED_CONCURRENCY READ_RPS WRITE_RPS STEADY_DURATION
export HOT_TRAFFIC_RATIO HOT_KEY_FRACTION MISS_RATIO

usage() {
  cat <<'USAGE'
Usage: load-tests/run.sh <command> [arguments...]

Commands:
  seed            Create link data (forwards arguments to seed.js)
  inspect         Validate the k6 script
  smoke           Run the short smoke profile
  ramp            Run the ramp profile
  steady          Run the steady profile
  stress          Run the stress profile
  seed-smoke      Seed data, then run smoke
  help            Show this help

Configuration is read from the environment. Common variables:
  BASE_URL, TEST_EMAIL, TEST_PASSWORD, AUTH_TOKEN, CODES_FILE
  SEED_COUNT, SEED_CONCURRENCY, READ_RPS, WRITE_RPS, STEADY_DURATION
  HOT_TRAFFIC_RATIO, HOT_KEY_FRACTION, MISS_RATIO

Example:
  BASE_URL=http://10.0.0.12:8080 TEST_EMAIL=load-test@example.invalid \
    TEST_PASSWORD='...' ./load-tests/run.sh seed-smoke
  READ_RPS=500 WRITE_RPS=10 STEADY_DURATION=5m ./load-tests/run.sh steady
USAGE
}

fail() {
  printf 'Error: %s\n' "$*" >&2
  exit 1
}

require_base_url() {
  [[ -n "$BASE_URL" ]] || fail 'Set BASE_URL to the target service URL.'
}

require_k6() {
  command -v k6 >/dev/null 2>&1 || fail 'k6 is not installed or not on PATH.'
}

require_node() {
  command -v node >/dev/null 2>&1 || fail 'Node.js is not installed or not on PATH.'
}

seed() {
  require_node
  require_base_url
  [[ -n "$TEST_PASSWORD" ]] || fail 'Set TEST_PASSWORD before seeding.'
  node "$SCRIPT_DIR/seed.js" "$@"
}

run_profile() {
  local profile=$1
  shift
  require_k6
  require_base_url
  [[ -f "$CODES_FILE" ]] || fail "Codes file not found: $CODES_FILE (run the seed command first)."
  if [[ -z "$AUTH_TOKEN" && -z "$TEST_PASSWORD" ]]; then
    fail 'Set TEST_PASSWORD or AUTH_TOKEN before running k6.'
  fi
  PROFILE=$profile
  export PROFILE
  k6 run --include-system-env-vars "$@" "$SCRIPT_DIR/redir.k6.js"
}

command_name=${1:-help}
if (( $# > 0 )); then
  shift
fi

case "$command_name" in
  help|-h|--help)
    usage
    ;;
  seed)
    seed "$@"
    ;;
  inspect)
    require_k6
    require_base_url
    k6 inspect --include-system-env-vars "$@" "$SCRIPT_DIR/redir.k6.js"
    ;;
  smoke|ramp|steady|stress)
    run_profile "$command_name" "$@"
    ;;
  seed-smoke)
    seed
    run_profile smoke "$@"
    ;;
  *)
    usage >&2
    fail "Unknown command: $command_name"
    ;;
esac
