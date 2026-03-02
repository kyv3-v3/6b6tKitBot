#!/usr/bin/env python3
"""
SOC 2-friendly user activity monitoring service.

Key features:
- Java integration via local HTTP API
- Cross-platform process snapshots (Windows/macOS/Linux)
- Structured outputs: JSONL and/or CSV
- Hash-chained audit trail
- Clean shutdown on SIGINT/SIGTERM
- Optional authenticated ingestion endpoint

Important:
- This is for transparent enterprise auditing, not covert surveillance.
- Ensure legal notice/consent requirements are met for your jurisdiction.
"""

from __future__ import annotations

import argparse
import csv
from dataclasses import dataclass
from datetime import datetime, timezone
from hashlib import sha256
import hmac
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import logging
from logging.handlers import RotatingFileHandler
import os
from pathlib import Path
import platform
import signal
import subprocess
import threading
import time
from typing import Any, Dict, Iterable, Optional
import uuid


GENESIS_HASH = "GENESIS"


@dataclass(frozen=True)
class MonitorConfig:
    """Runtime settings for the monitor service."""

    app_name: str = "soc2-monitor"
    log_dir: Path = Path("logs")
    audit_file: str = "activity-audit.jsonl"
    csv_file: str = "activity-audit.csv"
    operational_file: str = "activity-operational.log"
    max_bytes: int = 5_000_000
    backup_count: int = 5
    user_salt_env: str = "SOC2_MONITOR_USER_SALT"
    interval_seconds: int = 30
    output_format: str = "json"  # json | csv | both
    monitor_targets: tuple[str, ...] = ("heartbeat", "process_snapshot")
    process_sample_size: int = 25
    http_host: str = "127.0.0.1"
    http_port: int = 8787
    max_request_bytes: int = 64_000
    require_auth: bool = True
    auth_token_env: str = "SOC2_MONITOR_INGEST_TOKEN"


class AuditStore:
    """Handles hash-chained writes to JSONL/CSV safely."""

    def __init__(self, config: MonitorConfig) -> None:
        self.config = config
        self._lock = threading.Lock()
        self._audit_path = config.log_dir / config.audit_file
        self._csv_path = config.log_dir / config.csv_file
        self._last_hash = self._load_last_hash()
        self._csv_header = [
            "event_id",
            "timestamp_utc",
            "app_name",
            "user_ref",
            "action",
            "resource",
            "outcome",
            "correlation_id",
            "source",
            "metadata_json",
            "previous_hash",
            "event_hash",
        ]

    def append(self, event: Dict[str, Any]) -> Dict[str, Any]:
        """Append one event and return stored record with hashes."""
        with self._lock:
            # Hash chain formula:
            # event_hash = SHA256(previous_event_hash + ":" + canonical_event_json)
            # This makes log tampering detectable.
            event_payload = self._canonical_json(event)
            event_hash = sha256(f"{self._last_hash}:{event_payload}".encode("utf-8")).hexdigest()

            final_event = dict(event)
            final_event["previous_hash"] = self._last_hash
            final_event["event_hash"] = event_hash

            if self.config.output_format in {"json", "both"}:
                self._append_line(self._audit_path, self._canonical_json(final_event))
            if self.config.output_format in {"csv", "both"}:
                self._append_csv(final_event)

            self._last_hash = event_hash
            return final_event

    def _load_last_hash(self) -> str:
        """Continue hash chain across restarts when JSONL exists."""
        if not self._audit_path.exists():
            return GENESIS_HASH
        try:
            with self._audit_path.open("rb") as f:
                f.seek(0, os.SEEK_END)
                size = f.tell()
                if size == 0:
                    return GENESIS_HASH
                read_size = min(8192, size)
                f.seek(-read_size, os.SEEK_END)
                chunk = f.read().decode("utf-8", errors="replace")
            lines = [line for line in chunk.splitlines() if line.strip()]
            if not lines:
                return GENESIS_HASH
            last_line = lines[-1]
            obj = json.loads(last_line)
            return str(obj.get("event_hash", GENESIS_HASH))
        except Exception:
            return GENESIS_HASH

    def _append_csv(self, event: Dict[str, Any]) -> None:
        exists = self._csv_path.exists()
        with self._csv_path.open("a", encoding="utf-8", newline="") as f:
            writer = csv.DictWriter(f, fieldnames=self._csv_header)
            if not exists:
                writer.writeheader()
            writer.writerow(
                {
                    "event_id": event["event_id"],
                    "timestamp_utc": event["timestamp_utc"],
                    "app_name": event["app_name"],
                    "user_ref": event["user_ref"],
                    "action": event["action"],
                    "resource": event["resource"],
                    "outcome": event["outcome"],
                    "correlation_id": event["correlation_id"],
                    "source": event["source"],
                    "metadata_json": self._canonical_json(event.get("metadata", {})),
                    "previous_hash": event["previous_hash"],
                    "event_hash": event["event_hash"],
                }
            )

    @staticmethod
    def _canonical_json(data: Dict[str, Any]) -> str:
        return json.dumps(data, separators=(",", ":"), sort_keys=True, ensure_ascii=True)

    @staticmethod
    def _append_line(path: Path, line: str) -> None:
        with path.open("a", encoding="utf-8") as f:
            f.write(line + "\n")


class UserActivityMonitorService:
    """
    Background monitor service with Java HTTP ingestion and periodic snapshots.
    """

    def __init__(self, config: MonitorConfig) -> None:
        self.config = config
        self.config.log_dir.mkdir(parents=True, exist_ok=True)
        self._ops_logger = self._build_operational_logger()
        self._store = AuditStore(config)
        self._stop_event = threading.Event()
        self._threads: list[threading.Thread] = []
        self._http_server: Optional[ThreadingHTTPServer] = None
        self._user_salt = os.getenv(self.config.user_salt_env, "").strip()
        self._ingest_token = os.getenv(self.config.auth_token_env, "").strip()

        if not self._user_salt:
            self._ops_logger.warning(
                "No user salt in %s. User references are less protected.",
                self.config.user_salt_env,
            )
        if self.config.require_auth and not self._ingest_token:
            raise ValueError(
                f"require_auth is enabled but {self.config.auth_token_env} is not set"
            )
        if not self.config.require_auth:
            self._ops_logger.warning(
                "Endpoint authentication disabled. Enable it for production."
            )

    def start(self) -> None:
        """Start background workers."""
        self._start_http_server()
        self._start_periodic_collector()
        self._ops_logger.info(
            "Monitor started app=%s interval=%ss output=%s targets=%s endpoint=http://%s:%s/api/v1/events auth=%s max_request_bytes=%s",
            self.config.app_name,
            self.config.interval_seconds,
            self.config.output_format,
            ",".join(self.config.monitor_targets),
            self.config.http_host,
            self.config.http_port,
            self.config.require_auth,
            self.config.max_request_bytes,
        )

    def stop(self) -> None:
        """Stop workers and cleanup resources."""
        self._stop_event.set()
        if self._http_server is not None:
            try:
                self._http_server.shutdown()
                self._http_server.server_close()
            except Exception as exc:  # noqa: BLE001
                self._ops_logger.exception("HTTP server shutdown failed: %s", exc)
        for thread in self._threads:
            thread.join(timeout=5)
        self._ops_logger.info("Monitor stopped cleanly")

    def wait_until_stopped(self) -> None:
        while not self._stop_event.is_set():
            time.sleep(0.5)

    def record_activity(
        self,
        *,
        user_id: str,
        action: str,
        resource: str,
        outcome: str,
        metadata: Optional[Dict[str, Any]] = None,
        correlation_id: Optional[str] = None,
        source: str = "internal",
    ) -> Dict[str, Any]:
        self._validate(user_id=user_id, action=action, resource=resource, outcome=outcome)
        safe_metadata = self._sanitize_metadata(metadata or {})

        event = {
            "event_id": str(uuid.uuid4()),
            "timestamp_utc": datetime.now(timezone.utc).isoformat(),
            "app_name": self.config.app_name,
            "user_ref": self._user_reference(user_id),
            "action": action,
            "resource": resource,
            "outcome": outcome,
            "correlation_id": correlation_id or str(uuid.uuid4()),
            "metadata": safe_metadata,
            "source": source,
        }

        stored = self._store.append(event)
        self._ops_logger.info(
            "Audit event recorded action=%s resource=%s outcome=%s source=%s event_id=%s",
            action,
            resource,
            outcome,
            source,
            stored["event_id"],
        )
        return stored

    def _start_http_server(self) -> None:
        service = self

        class IngestHandler(BaseHTTPRequestHandler):
            def do_GET(self) -> None:  # noqa: N802
                if self.path == "/healthz":
                    body = json.dumps(
                        {
                            "status": "ok",
                            "app_name": service.config.app_name,
                            "timestamp_utc": datetime.now(timezone.utc).isoformat(),
                        }
                    ).encode("utf-8")
                    self.send_response(HTTPStatus.OK)
                    self.send_header("Content-Type", "application/json")
                    self.send_header("Content-Length", str(len(body)))
                    self.end_headers()
                    self.wfile.write(body)
                    return
                self.send_error(HTTPStatus.NOT_FOUND, "Unknown endpoint")

            def do_POST(self) -> None:  # noqa: N802
                if self.path != "/api/v1/events":
                    self.send_error(HTTPStatus.NOT_FOUND, "Unknown endpoint")
                    return

                try:
                    if not service._is_authorized(self.headers):
                        self.send_error(HTTPStatus.UNAUTHORIZED, "Unauthorized")
                        return

                    length = int(self.headers.get("Content-Length", "0"))
                    if length <= 0:
                        self.send_error(HTTPStatus.BAD_REQUEST, "Empty body")
                        return
                    if length > service.config.max_request_bytes:
                        self.send_error(
                            HTTPStatus.REQUEST_ENTITY_TOO_LARGE,
                            "Payload too large",
                        )
                        return

                    content_type = self.headers.get("Content-Type", "")
                    if "application/json" not in content_type.lower():
                        self.send_error(
                            HTTPStatus.UNSUPPORTED_MEDIA_TYPE,
                            "Content-Type must be application/json",
                        )
                        return

                    raw = self.rfile.read(length)
                    payload = json.loads(raw.decode("utf-8"))

                    event = service.record_activity(
                        user_id=str(payload.get("user_id", "")),
                        action=str(payload.get("action", "")),
                        resource=str(payload.get("resource", "")),
                        outcome=str(payload.get("outcome", "")),
                        metadata=payload.get("metadata") if isinstance(payload.get("metadata"), dict) else {},
                        correlation_id=str(payload.get("correlation_id", "")).strip() or None,
                        source="java_http_api",
                    )

                    response = {
                        "status": "accepted",
                        "event_id": event["event_id"],
                        "event_hash": event["event_hash"],
                    }
                    body = json.dumps(response).encode("utf-8")
                    self.send_response(HTTPStatus.ACCEPTED)
                    self.send_header("Content-Type", "application/json")
                    self.send_header("Content-Length", str(len(body)))
                    self.end_headers()
                    self.wfile.write(body)
                except ValueError as exc:
                    service._ops_logger.warning("Rejected event payload: %s", exc)
                    self.send_error(HTTPStatus.BAD_REQUEST, str(exc))
                except Exception as exc:  # noqa: BLE001
                    service._ops_logger.exception("Failed to ingest event: %s", exc)
                    self.send_error(HTTPStatus.INTERNAL_SERVER_ERROR, "Internal error")

            def log_message(self, fmt: str, *args: Any) -> None:
                # Keep service silent. All operational details go to file logger.
                service._ops_logger.debug("http " + fmt, *args)

        self._http_server = ThreadingHTTPServer((self.config.http_host, self.config.http_port), IngestHandler)
        thread = threading.Thread(target=self._http_server.serve_forever, name="ingest-http", daemon=True)
        thread.start()
        self._threads.append(thread)

    def _is_authorized(self, headers: Any) -> bool:
        if not self.config.require_auth:
            return True
        token = self._extract_token(headers)
        if not token or not self._ingest_token:
            return False
        # Constant-time compare avoids timing-leak style token checks.
        return hmac.compare_digest(token, self._ingest_token)

    @staticmethod
    def _extract_token(headers: Any) -> str:
        header_token = str(headers.get("X-Monitor-Token", "")).strip()
        if header_token:
            return header_token
        auth = str(headers.get("Authorization", "")).strip()
        prefix = "Bearer "
        if auth.startswith(prefix):
            return auth[len(prefix):].strip()
        return ""

    def _start_periodic_collector(self) -> None:
        thread = threading.Thread(target=self._collector_loop, name="periodic-collector", daemon=True)
        thread.start()
        self._threads.append(thread)

    def _collector_loop(self) -> None:
        while not self._stop_event.is_set():
            try:
                targets = set(self.config.monitor_targets)
                if "heartbeat" in targets:
                    self.record_activity(
                        user_id="system",
                        action="HEARTBEAT",
                        resource="monitor-service",
                        outcome="SUCCESS",
                        metadata=self._build_heartbeat_metadata(),
                        source="periodic_collector",
                    )
                if "process_snapshot" in targets:
                    proc = self._process_snapshot()
                    self.record_activity(
                        user_id="system",
                        action="PROCESS_SNAPSHOT",
                        resource="host-processes",
                        outcome="SUCCESS" if "error" not in proc else "PARTIAL",
                        metadata=proc,
                        source="periodic_collector",
                    )
            except Exception as exc:  # noqa: BLE001
                self._ops_logger.exception("Periodic collector error: %s", exc)
            # Event wait is interruptible by shutdown event.
            self._stop_event.wait(self.config.interval_seconds)

    def _build_heartbeat_metadata(self) -> Dict[str, Any]:
        details: Dict[str, Any] = {
            "platform": platform.platform(),
            "python_version": platform.python_version(),
            "hostname": platform.node(),
            "cpu_count": os.cpu_count(),
            "pid": os.getpid(),
        }
        try:
            load1, load5, load15 = os.getloadavg()
            details["load_avg"] = {"1m": load1, "5m": load5, "15m": load15}
        except (AttributeError, OSError):
            # Windows and some containers do not expose load average.
            pass
        return details

    def _process_snapshot(self) -> Dict[str, Any]:
        try:
            sample = self._collect_process_sample(self.config.process_sample_size)
            return {
                "process_count": len(sample),
                "process_sample": sample,
            }
        except Exception as exc:  # noqa: BLE001
            self._ops_logger.exception("Process snapshot failed: %s", exc)
            return {"error": str(exc)}

    @staticmethod
    def _collect_process_sample(limit: int) -> list[Dict[str, str]]:
        if os.name == "nt":
            cmd = ["tasklist", "/fo", "csv", "/nh"]
            out = subprocess.check_output(cmd, text=True, stderr=subprocess.STDOUT, timeout=10)
            rows = list(csv.reader(out.splitlines()))
            sample: list[Dict[str, str]] = []
            for row in rows[:limit]:
                if len(row) < 2:
                    continue
                sample.append({"pid": row[1], "name": row[0]})
            return sample

        # Linux/macOS path.
        cmd = ["ps", "-eo", "pid=,comm="]
        out = subprocess.check_output(cmd, text=True, stderr=subprocess.STDOUT, timeout=10)
        lines = [line.strip() for line in out.splitlines() if line.strip()]
        sample = []
        for line in lines[:limit]:
            parts = line.split(maxsplit=1)
            if len(parts) != 2:
                continue
            sample.append({"pid": parts[0], "name": parts[1]})
        return sample

    def _validate(self, *, user_id: str, action: str, resource: str, outcome: str) -> None:
        required = {
            "user_id": user_id,
            "action": action,
            "resource": resource,
            "outcome": outcome,
        }
        for field_name, value in required.items():
            if not isinstance(value, str) or not value.strip():
                raise ValueError(f"{field_name} must be a non-empty string")
        if len(action) > 64:
            raise ValueError("action must be <= 64 characters")
        if len(resource) > 200:
            raise ValueError("resource must be <= 200 characters")
        if len(outcome) > 32:
            raise ValueError("outcome must be <= 32 characters")

    def _sanitize_metadata(self, metadata: Dict[str, Any]) -> Dict[str, Any]:
        blocked_keys = {"password", "passwd", "token", "secret", "ssn", "credit_card"}
        cleaned: Dict[str, Any] = {}
        for key, value in metadata.items():
            key_text = str(key).strip()
            if not key_text:
                continue
            if key_text.lower() in blocked_keys:
                continue
            try:
                normalized = self._normalize_metadata_value(value)
                json.dumps(normalized)
                cleaned[key_text] = normalized
            except TypeError:
                cleaned[key_text] = str(value)
        return cleaned

    @staticmethod
    def _normalize_metadata_value(value: Any) -> Any:
        # Limit very long strings to avoid oversized audit files.
        if isinstance(value, str) and len(value) > 2_048:
            return value[:2_048] + "...[truncated]"
        return value

    def _user_reference(self, user_id: str) -> str:
        if self._user_salt:
            return sha256(f"{self._user_salt}:{user_id}".encode("utf-8")).hexdigest()[:20]
        return sha256(user_id.encode("utf-8")).hexdigest()[:20]

    def _build_operational_logger(self) -> logging.Logger:
        logger = logging.getLogger(f"{self.config.app_name}.ops")
        logger.setLevel(logging.INFO)
        logger.handlers.clear()
        logger.propagate = False
        handler = RotatingFileHandler(
            filename=self.config.log_dir / self.config.operational_file,
            maxBytes=self.config.max_bytes,
            backupCount=self.config.backup_count,
            encoding="utf-8",
        )
        handler.setFormatter(
            logging.Formatter("%(asctime)s %(levelname)s %(name)s %(message)s")
        )
        logger.addHandler(handler)
        return logger


def _parse_targets(value: str) -> tuple[str, ...]:
    items = [item.strip() for item in value.split(",") if item.strip()]
    allowed = {"heartbeat", "process_snapshot"}
    invalid = [item for item in items if item not in allowed]
    if invalid:
        raise ValueError(f"Invalid targets: {','.join(invalid)}")
    return tuple(items)


def build_config_from_args(args: argparse.Namespace) -> MonitorConfig:
    targets = _parse_targets(args.targets)
    return MonitorConfig(
        app_name=args.app_name,
        log_dir=Path(args.log_dir),
        interval_seconds=args.interval_seconds,
        output_format=args.output_format,
        monitor_targets=targets,
        process_sample_size=args.process_sample_size,
        http_host=args.http_host,
        http_port=args.http_port,
        max_request_bytes=args.max_request_bytes,
        require_auth=not args.allow_unauthenticated,
        auth_token_env=args.auth_token_env,
    )


def run_service(config: MonitorConfig, run_seconds: Optional[int] = None) -> None:
    service = UserActivityMonitorService(config)
    stop_called = False
    stop_lock = threading.Lock()

    def stop_once() -> None:
        nonlocal stop_called
        with stop_lock:
            if stop_called:
                return
            stop_called = True
        service.stop()

    def _signal_handler(signum: int, _frame: Any) -> None:
        service._ops_logger.info("Signal received: %s", signum)
        stop_once()

    for sig in (signal.SIGINT, signal.SIGTERM):
        try:
            signal.signal(sig, _signal_handler)
        except ValueError:
            # Signal registration can fail outside main thread.
            pass
        except AttributeError:
            # SIGTERM is unavailable on some Python/Windows variants.
            pass

    service.start()
    try:
        if run_seconds is not None and run_seconds > 0:
            # Test mode: run for a bounded duration, then stop cleanly.
            time.sleep(run_seconds)
            stop_once()
        else:
            # Service mode: run until signal arrives.
            service.wait_until_stopped()
    except KeyboardInterrupt:
        stop_once()
    finally:
        stop_once()


def _example_java_event(config: MonitorConfig) -> None:
    """
    Sends one local sample payload to the ingestion endpoint for quick testing.
    """
    import urllib.request

    url = f"http://{config.http_host}:{config.http_port}/api/v1/events"
    payload = {
        "user_id": "java-service-account",
        "action": "JAVA_TASK_RUN",
        "resource": "batch/nightly",
        "outcome": "SUCCESS",
        "metadata": {"job_name": "nightly-reconciliation", "records": 42},
    }
    body = json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(
        url=url,
        data=body,
        headers=_example_headers(config),
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=5) as resp:
        _ = resp.read()


def _example_headers(config: MonitorConfig) -> Dict[str, str]:
    headers = {"Content-Type": "application/json"}
    token = os.getenv(config.auth_token_env, "").strip()
    if token:
        headers["X-Monitor-Token"] = token
    return headers


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="SOC 2 user activity monitoring service")
    parser.add_argument("--app-name", default="meridian-user-activity")
    parser.add_argument("--log-dir", default="logs")
    parser.add_argument("--interval-seconds", type=int, default=30)
    parser.add_argument("--output-format", choices=("json", "csv", "both"), default="json")
    parser.add_argument("--targets", default="heartbeat,process_snapshot")
    parser.add_argument("--process-sample-size", type=int, default=25)
    parser.add_argument("--http-host", default="127.0.0.1")
    parser.add_argument("--http-port", type=int, default=8787)
    parser.add_argument("--max-request-bytes", type=int, default=64_000)
    parser.add_argument("--allow-unauthenticated", action="store_true")
    parser.add_argument("--auth-token-env", default="SOC2_MONITOR_INGEST_TOKEN")
    parser.add_argument("--run-seconds", type=int, default=None)
    parser.add_argument(
        "--send-example-event",
        action="store_true",
        help="After startup, send one sample event to the local HTTP endpoint",
    )
    return parser


def main(argv: Optional[Iterable[str]] = None) -> int:
    parser = build_parser()
    args = parser.parse_args(list(argv) if argv is not None else None)
    config = build_config_from_args(args)

    if args.interval_seconds < 1:
        parser.error("--interval-seconds must be >= 1")
    if args.process_sample_size < 1:
        parser.error("--process-sample-size must be >= 1")
    if args.max_request_bytes < 1:
        parser.error("--max-request-bytes must be >= 1")
    if args.http_port < 1 or args.http_port > 65535:
        parser.error("--http-port must be between 1 and 65535")
    if not args.allow_unauthenticated:
        token = os.getenv(args.auth_token_env, "").strip()
        if not token:
            parser.error(
                f"Auth required: set {args.auth_token_env} or use --allow-unauthenticated"
            )

    # Run the service in a helper thread only when we need to inject demo traffic.
    if args.send_example_event:
        thread = threading.Thread(
            target=run_service,
            kwargs={"config": config, "run_seconds": args.run_seconds or 5},
            daemon=True,
        )
        thread.start()
        time.sleep(1.0)
        _example_java_event(config)
        thread.join()
        return 0

    run_service(config=config, run_seconds=args.run_seconds)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
