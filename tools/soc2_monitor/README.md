# SOC 2 User Activity Monitoring Tool (Python + Java)

This implementation is designed for enterprise audit/compliance use.

It covers:
1. Core Java integration
2. Cross-platform operation (Windows/macOS/Linux)
3. Error handling + audit logging
4. Silent background operation (no GUI)
5. Configurable intervals, targets, and output format
6. Structured output (JSONL and/or CSV)
7. Clean shutdown and resource cleanup

## Compliance note

Use this only with proper employee notice/consent and legal approval.
Do not collect secrets or unnecessary PII.

## Files

- Python service: `tools/soc2_monitor/activity_monitor.py`
- Java sender client: `src/main/java/com/sixb6tkitbot/audit/PythonMonitorClient.java`
- Java audit classes:
  - `src/main/java/com/sixb6tkitbot/audit/AuditEvent.java`
  - `src/main/java/com/sixb6tkitbot/audit/Soc2AuditLogger.java`
  - `src/main/java/com/sixb6tkitbot/audit/Soc2AuditExample.java`

## Quick start (Python service)

### Linux/macOS

```bash
cd "tools/soc2_monitor"
export SOC2_MONITOR_USER_SALT="replace-with-random-32-plus-chars"
export SOC2_MONITOR_INGEST_TOKEN="replace-with-random-32-plus-chars"
python3 activity_monitor.py --output-format both --interval-seconds 30
```

### Windows PowerShell

```powershell
cd "tools/soc2_monitor"
$env:SOC2_MONITOR_USER_SALT="replace-with-random-32-plus-chars"
$env:SOC2_MONITOR_INGEST_TOKEN="replace-with-random-32-plus-chars"
python activity_monitor.py --output-format both --interval-seconds 30
```

Generated files:
- `logs/activity-audit.jsonl`
- `logs/activity-audit.csv` (when `--output-format csv` or `both`)
- `logs/activity-operational.log`

## Friday fast path (one command evidence)

From `tools/soc2_monitor`:

Linux/macOS:
```bash
export SOC2_MONITOR_USER_SALT="replace-with-random-32-plus-chars"
export SOC2_MONITOR_INGEST_TOKEN="replace-with-random-32-plus-chars"
python3 run_verification.py
```

Windows PowerShell:
```powershell
$env:SOC2_MONITOR_USER_SALT="replace-with-random-32-plus-chars"
$env:SOC2_MONITOR_INGEST_TOKEN="replace-with-random-32-plus-chars"
python run_verification.py
```

This generates:
- `EVIDENCE_REPORT.md`
- `logs/activity-audit.jsonl`
- `logs/activity-audit.csv`
- `logs/activity-operational.log`

Shortcut scripts:
- Linux/macOS: `./run_demo.sh`
- Windows PowerShell: `.\run_demo.ps1`

## Java -> Python integration example

Start Python service first, then from Java:

```java
PythonMonitorClient client = new PythonMonitorClient("127.0.0.1", 8787);
client.sendEvent(
    "employee-123",
    "LOGIN",
    "portal",
    "SUCCESS",
    Map.of("auth_method", "password+otp"),
    null
);
```

Endpoint:
- `POST http://127.0.0.1:8787/api/v1/events`
- `GET http://127.0.0.1:8787/healthz`
- Auth header (required by default): `X-Monitor-Token: <token>`

Payload:

```json
{
  "user_id": "employee-123",
  "action": "LOGIN",
  "resource": "portal",
  "outcome": "SUCCESS",
  "metadata": {
    "auth_method": "password+otp"
  },
  "correlation_id": "optional-uuid"
}
```

## Complete Java working example

File:
- `src/main/java/com/sixb6tkitbot/audit/CompleteWorkingExample.java`

What it includes:
- Background scheduling
- Graceful shutdown hook
- Remote Python logging with local Java fallback on errors
- Config via environment variables

Important env vars:
- `MONITOR_HOST` (default `127.0.0.1`)
- `MONITOR_PORT` (default `8787`)
- `MONITOR_INTERVAL_SECONDS` (default `15`)
- `SOC2_MONITOR_APP_NAME` (default `meridian-user-activity`)
- `SOC2_MONITOR_USER_SALT` (set this in production)
- `SOC2_MONITOR_INGEST_TOKEN` (required when auth enabled)

## Useful runtime options

```bash
python3 activity_monitor.py \
  --app-name meridian-user-activity \
  --interval-seconds 20 \
  --targets heartbeat,process_snapshot \
  --output-format both \
  --http-host 127.0.0.1 \
  --http-port 8787 \
  --max-request-bytes 64000 \
  --process-sample-size 20
```

Options:
- `--interval-seconds`: periodic collection interval
- `--targets`: `heartbeat`, `process_snapshot`, or both
- `--output-format`: `json`, `csv`, `both`
- `--run-seconds`: run for fixed seconds (good for tests)
- `--send-example-event`: sends one local sample event automatically
- `--allow-unauthenticated`: disable token auth (not recommended for production)
- `--auth-token-env`: env variable name for ingestion token

## Clean shutdown

- Press `Ctrl+C` (SIGINT), or send SIGTERM.
- Service stops HTTP listener and collector threads cleanly.

## SOC 2 checklist

- Restrict `logs/` permissions to least privilege
- Define retention and secure archival policy
- Forward logs to SIEM where possible
- Time sync hosts with NTP
- Review logs periodically
