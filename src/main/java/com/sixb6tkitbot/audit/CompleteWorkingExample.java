package com.sixb6tkitbot.audit;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Complete Java example for production-style integration.
 *
 * Features:
 * - Background scheduler
 * - Error handling with local fallback audit logging
 * - Configurable parameters via environment variables
 * - Clean shutdown hook
 */
public final class CompleteWorkingExample {
    private static final Logger LOG = Logger.getLogger(CompleteWorkingExample.class.getName());

    private final PythonMonitorClient remoteClient;
    private final Soc2AuditLogger localFallbackLogger;
    private final ScheduledExecutorService scheduler;
    private final int intervalSeconds;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final CountDownLatch shutdownLatch = new CountDownLatch(1);

    public CompleteWorkingExample(
        String host,
        int port,
        String token,
        int intervalSeconds,
        String appName,
        String salt
    ) throws IOException {
        if (intervalSeconds < 1) throw new IllegalArgumentException("intervalSeconds must be >= 1");
        this.remoteClient = new PythonMonitorClient(host, port, token, 3, Duration.ofMillis(250));
        this.localFallbackLogger = new Soc2AuditLogger(Path.of("logs"), appName, salt);
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "monitor-heartbeat");
            t.setDaemon(true);
            return t;
        });
        this.intervalSeconds = intervalSeconds;
    }

    public void start() {
        if (!running.compareAndSet(false, true)) return;
        scheduler.scheduleAtFixedRate(this::emitHeartbeatSafely, 0, intervalSeconds, TimeUnit.SECONDS);
        LOG.info("CompleteWorkingExample started");
    }

    public void stop() {
        if (!running.compareAndSet(true, false)) return;
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            scheduler.shutdownNow();
        }
        shutdownLatch.countDown();
        LOG.info("CompleteWorkingExample stopped");
    }

    public void emitBusinessEvent(
        String userId,
        String action,
        String resource,
        String outcome,
        Map<String, String> metadata
    ) {
        String correlationId = UUID.randomUUID().toString();
        try {
            remoteClient.sendEvent(userId, action, resource, outcome, metadata, correlationId);
        } catch (Exception remoteError) { // IOException + InterruptedException + IllegalArgumentException
            if (remoteError instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            // Fallback keeps an auditable record even when Python endpoint is unavailable.
            LOG.log(Level.WARNING, "Remote Python monitor unavailable. Using local fallback logger.", remoteError);
            try {
                localFallbackLogger.recordActivity(
                    userId,
                    action,
                    resource,
                    outcome,
                    merge(metadata, Map.of("fallback_mode", "local_java_logger")),
                    correlationId
                );
            } catch (Exception localError) {
                LOG.log(Level.SEVERE, "Local fallback logging failed", localError);
            }
        }
    }

    private void emitHeartbeatSafely() {
        emitBusinessEvent(
            "system-service",
            "JAVA_HEARTBEAT",
            "java-service",
            "SUCCESS",
            Map.of("uptime_epoch_ms", Long.toString(System.currentTimeMillis()))
        );
    }

    private static Map<String, String> merge(Map<String, String> a, Map<String, String> b) {
        java.util.LinkedHashMap<String, String> out = new java.util.LinkedHashMap<>();
        if (a != null) out.putAll(a);
        out.putAll(b);
        return out;
    }

    /**
     * Demo entrypoint.
     *
     * Env vars:
     * - MONITOR_HOST (default 127.0.0.1)
     * - MONITOR_PORT (default 8787)
     * - MONITOR_INTERVAL_SECONDS (default 15)
     * - SOC2_MONITOR_APP_NAME (default meridian-user-activity)
     * - SOC2_MONITOR_USER_SALT (default change-me-in-production)
     * - SOC2_MONITOR_INGEST_TOKEN (required when Python auth is enabled)
     */
    public static void main(String[] args) throws Exception {
        String host = System.getenv().getOrDefault("MONITOR_HOST", "127.0.0.1");
        int port = parseIntEnv("MONITOR_PORT", 8787);
        int interval = parseIntEnv("MONITOR_INTERVAL_SECONDS", 15);
        String appName = System.getenv().getOrDefault("SOC2_MONITOR_APP_NAME", "meridian-user-activity");
        String salt = System.getenv().getOrDefault("SOC2_MONITOR_USER_SALT", "change-me-in-production");
        String token = System.getenv().getOrDefault("SOC2_MONITOR_INGEST_TOKEN", "");

        CompleteWorkingExample service = new CompleteWorkingExample(host, port, token, interval, appName, salt);
        Runtime.getRuntime().addShutdownHook(new Thread(service::stop));

        service.start();

        // Example business events.
        service.emitBusinessEvent(
            "employee-123",
            "LOGIN",
            "portal",
            "SUCCESS",
            Map.of("auth_method", "password+otp")
        );
        service.emitBusinessEvent(
            "employee-123",
            "EXPORT_REPORT",
            "finance/monthly",
            "DENIED",
            Map.of("reason", "missing_role")
        );

        // Keep process alive until interrupted. This is background-service behavior.
        service.shutdownLatch.await();
    }

    private static int parseIntEnv(String name, int fallback) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) return fallback;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            LOG.log(Level.WARNING, "Invalid int env {0}={1}. Using default {2}.", new Object[] {name, value, fallback});
            return fallback;
        }
    }
}
