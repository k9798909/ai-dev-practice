#!/usr/bin/env bash
set -euo pipefail

# StaffHub 根目錄統一驗證指令（Linux / macOS / CI）。
# 用法：./verify.sh [all|backend|frontend]

SCOPE="${1:-all}"
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

run_step() {
  local label="$1"
  local workdir="$2"
  shift 2
  echo "==> ${label}"
  (cd "${workdir}" && "$@")
  echo "[PASS] ${label}"
}

case "${SCOPE}" in
  all|backend|frontend) ;;
  *)
    echo "Usage: ./verify.sh [all|backend|frontend]" >&2
    exit 1
    ;;
esac

if [[ "${SCOPE}" == "all" || "${SCOPE}" == "backend" ]]; then
  run_step "Backend verify (compile, test, package, spotless:check)" \
    "${REPO_ROOT}/staffhub-backend" \
    ./mvnw verify -B -ntp
fi

if [[ "${SCOPE}" == "all" || "${SCOPE}" == "frontend" ]]; then
  run_step "Frontend type-check" "${REPO_ROOT}/staffhub-frontend" npm run type-check
  run_step "Frontend oxlint" "${REPO_ROOT}/staffhub-frontend" npx oxlint .
  run_step "Frontend eslint" "${REPO_ROOT}/staffhub-frontend" npx eslint .
  run_step "Frontend unit tests" "${REPO_ROOT}/staffhub-frontend" npm run test:unit -- --run
  run_step "Frontend build" "${REPO_ROOT}/staffhub-frontend" npm run build-only
fi

echo "[DONE] All requested verification steps passed."
