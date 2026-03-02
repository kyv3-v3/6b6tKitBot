# Delivery Checklist (Friday 5pm)

Use this list in order.

## 1) Pre-demo setup

- [ ] Open terminal in `tools/soc2_monitor`
- [ ] Set env var:
  - Linux/macOS: `export SOC2_MONITOR_USER_SALT="your-random-value"`
  - Windows PowerShell: `$env:SOC2_MONITOR_USER_SALT="your-random-value"`
- [ ] Set ingest token:
  - Linux/macOS: `export SOC2_MONITOR_INGEST_TOKEN="your-random-value"`
  - Windows PowerShell: `$env:SOC2_MONITOR_INGEST_TOKEN="your-random-value"`
- [ ] Run: `python3 run_verification.py` (or `python run_verification.py` on Windows)

## 2) Files to show manager

- [ ] `tools/soc2_monitor/EVIDENCE_REPORT.md`
- [ ] `tools/soc2_monitor/logs/activity-audit.jsonl`
- [ ] `tools/soc2_monitor/logs/activity-audit.csv`
- [ ] `tools/soc2_monitor/logs/activity-operational.log`
- [ ] `tools/soc2_monitor/PRESENTATION_5_MIN.md`

## 3) Java integration proof points

- [ ] Show `src/main/java/com/sixb6tkitbot/audit/PythonMonitorClient.java`
- [ ] Show `src/main/java/com/sixb6tkitbot/audit/Soc2AuditExample.java` (`demoPythonBridge`)
- [ ] State endpoint: `POST http://127.0.0.1:8787/api/v1/events`

## 4) Key statements to say

- [ ] "This is transparent audit logging, not covert surveillance."
- [ ] "Events are timestamped, structured, and hash-chained."
- [ ] "Service runs in background and exits cleanly."
- [ ] "Configuration is parameterized (interval, output format, targets)."

## 5) If something fails

- [ ] Re-run `python3 run_verification.py`
- [ ] Check `logs/activity-operational.log`
- [ ] Confirm Python version with `python3 --version`
