#!/usr/bin/env python3
"""
End-to-end verifier for the SOC 2 activity monitor.

What it does:
1. Runs the monitor briefly with sample traffic
2. Validates output files exist
3. Validates hash chain integrity in JSONL
4. Writes a manager-friendly evidence report
"""

from __future__ import annotations

from datetime import datetime, timezone
import json
import os
from pathlib import Path
import platform
import shutil
import subprocess
import sys
from typing import Any


ROOT = Path(__file__).resolve().parent
LOG_DIR = ROOT / "logs"
REPORT_PATH = ROOT / "EVIDENCE_REPORT.md"


def run_command(cmd: list[str]) -> tuple[int, str, str]:
    token = os.environ.get("SOC2_MONITOR_INGEST_TOKEN", "verification-token")
    proc = subprocess.run(
        cmd,
        cwd=str(ROOT),
        text=True,
        capture_output=True,
        env={
            **os.environ,
            "SOC2_MONITOR_USER_SALT": os.environ.get(
                "SOC2_MONITOR_USER_SALT", "verification-salt"
            ),
            "SOC2_MONITOR_INGEST_TOKEN": token,
        },
    )
    return proc.returncode, proc.stdout, proc.stderr


def load_jsonl(path: Path) -> list[dict[str, Any]]:
    rows: list[dict[str, Any]] = []
    with path.open("r", encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line:
                continue
            rows.append(json.loads(line))
    return rows


def verify_chain(rows: list[dict[str, Any]]) -> tuple[bool, str]:
    previous = "GENESIS"
    for i, row in enumerate(rows, start=1):
        if row.get("previous_hash") != previous:
            return False, f"Chain break at line {i}: expected previous_hash={previous}"
        previous = str(row.get("event_hash", ""))
        if not previous:
            return False, f"Missing event_hash at line {i}"
    return True, "Hash chain verified"


def main() -> int:
    # Clean old logs to keep report deterministic.
    shutil.rmtree(LOG_DIR, ignore_errors=True)

    cmd = [
        sys.executable,
        "activity_monitor.py",
        "--output-format",
        "both",
        "--interval-seconds",
        "1",
        "--run-seconds",
        "4",
        "--send-example-event",
    ]
    rc, stdout, stderr = run_command(cmd)

    jsonl = LOG_DIR / "activity-audit.jsonl"
    csv = LOG_DIR / "activity-audit.csv"
    ops = LOG_DIR / "activity-operational.log"

    checks: list[tuple[str, bool, str]] = []
    checks.append(("Monitor process exit code", rc == 0, f"exit_code={rc}"))
    checks.append(("JSONL output file", jsonl.exists(), str(jsonl)))
    checks.append(("CSV output file", csv.exists(), str(csv)))
    checks.append(("Operational log file", ops.exists(), str(ops)))

    rows: list[dict[str, Any]] = []
    if jsonl.exists():
        try:
            rows = load_jsonl(jsonl)
            checks.append(("JSONL contains events", len(rows) > 0, f"event_count={len(rows)}"))
            ok_chain, msg_chain = verify_chain(rows)
            checks.append(("Tamper-evident hash chain", ok_chain, msg_chain))
            checks.append(
                (
                    "Java ingestion path exercised",
                    any(r.get("source") == "java_http_api" for r in rows),
                    "expected source=java_http_api",
                )
            )
        except Exception as exc:  # noqa: BLE001
            checks.append(("JSONL parse/verify", False, str(exc)))
    else:
        checks.append(("JSONL parse/verify", False, "JSONL file missing"))

    passed = all(ok for _, ok, _ in checks)

    now = datetime.now(timezone.utc).isoformat()
    lines: list[str] = []
    lines.append("# SOC 2 Activity Monitor - Evidence Report")
    lines.append("")
    lines.append(f"- Generated UTC: `{now}`")
    lines.append(f"- Host OS: `{platform.platform()}`")
    lines.append(f"- Python: `{platform.python_version()}`")
    lines.append(f"- Overall result: `{'PASS' if passed else 'FAIL'}`")
    lines.append("")
    lines.append("## Verification checks")
    lines.append("")
    lines.append("| Check | Result | Details |")
    lines.append("|---|---|---|")
    for name, ok, details in checks:
        lines.append(f"| {name} | {'PASS' if ok else 'FAIL'} | {details} |")
    lines.append("")
    lines.append("## Output summary")
    lines.append("")
    lines.append(f"- JSONL events: `{len(rows)}`")
    if rows:
        lines.append(f"- First event action: `{rows[0].get('action')}`")
        lines.append(f"- Last event action: `{rows[-1].get('action')}`")
        lines.append(f"- Last event hash: `{rows[-1].get('event_hash')}`")
    lines.append("")
    lines.append("## Command used")
    lines.append("")
    lines.append("```bash")
    lines.append(" ".join(cmd))
    lines.append("```")
    lines.append("")
    lines.append("## Process output")
    lines.append("")
    lines.append("### stdout")
    lines.append("```text")
    lines.append(stdout.strip() or "(empty)")
    lines.append("```")
    lines.append("")
    lines.append("### stderr")
    lines.append("```text")
    lines.append(stderr.strip() or "(empty)")
    lines.append("```")
    lines.append("")
    lines.append("## Notes")
    lines.append("")
    lines.append("- This report validates technical operation and audit trail structure.")
    lines.append("- SOC 2 organizational controls (access review, retention policy, incident response) are operational responsibilities.")

    REPORT_PATH.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"Report written: {REPORT_PATH}")
    print(f"Result: {'PASS' if passed else 'FAIL'}")
    return 0 if passed else 1


if __name__ == "__main__":
    raise SystemExit(main())
