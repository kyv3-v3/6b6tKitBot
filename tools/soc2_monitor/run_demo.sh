#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

if [[ -z "${SOC2_MONITOR_USER_SALT:-}" ]]; then
  export SOC2_MONITOR_USER_SALT="replace-with-random-32-plus-chars"
fi
if [[ -z "${SOC2_MONITOR_INGEST_TOKEN:-}" ]]; then
  export SOC2_MONITOR_INGEST_TOKEN="replace-with-random-32-plus-chars"
fi

python3 run_verification.py

echo
echo "Done. Open:"
echo "  tools/soc2_monitor/EVIDENCE_REPORT.md"
