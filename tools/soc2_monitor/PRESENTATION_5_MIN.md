# 5-Minute Manager Presentation (Friday)

## 1) Opening (30 seconds)

"I implemented a SOC 2-oriented User Activity Monitoring Tool with Java integration and Python service runtime.  
It runs silently in the background, logs structured events, and provides tamper-evident audit records."

## 2) Requirements coverage (90 seconds)

1. **Core Java integration**  
   Java client posts events to Python endpoint (`PythonMonitorClient`).
2. **Cross-platform support**  
   Windows/macOS/Linux process snapshot support in Python collector.
3. **Error handling + audit logging**  
   Input validation, exception handling, rotating operational logs.
4. **Silent background operation**  
   No GUI, threaded service, local endpoint.
5. **Configurable parameters**  
   CLI flags for interval, targets, output format, host/port.
6. **Structured output**  
   JSONL + optional CSV output.
7. **Clean shutdown**  
   SIGINT/SIGTERM handling with server/thread cleanup.

## 3) Live demo commands (90 seconds)

From `tools/soc2_monitor`:

```bash
export SOC2_MONITOR_USER_SALT="your-random-value"
python3 run_verification.py
```

Then show:
- `EVIDENCE_REPORT.md`
- `logs/activity-audit.jsonl`
- `logs/activity-audit.csv`
- `logs/activity-operational.log`

## 4) SOC 2 positioning (60 seconds)

- Audit trail is structured, timestamped, and hash-chained.  
- Sensitive fields are filtered (`password`, `token`, `secret`, etc.).  
- Operational logs capture errors for incident review.  
- Local endpoint default (`127.0.0.1`) reduces exposure surface.
- Ingestion endpoint supports token authentication (`X-Monitor-Token`).

## 5) Close (30 seconds)

"The tool is operational now, and the verification report demonstrates end-to-end functionality.  
Next step is integrating event calls at key business actions in production workflows."
