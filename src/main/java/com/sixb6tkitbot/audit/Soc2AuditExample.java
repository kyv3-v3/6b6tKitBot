package com.sixb6tkitbot.audit;

import java.nio.file.Path;
import java.util.Map;

/**
 * Minimal executable example.
 *
 * Run from IDE or call demo() from addon startup logic.
 */
public final class Soc2AuditExample {
    private Soc2AuditExample() {
    }

    public static void demo() throws Exception {
        String salt = System.getenv().getOrDefault("SOC2_MONITOR_USER_SALT", "change-me-in-production");
        Soc2AuditLogger logger = new Soc2AuditLogger(Path.of("logs"), "meridian-user-activity", salt);

        logger.recordActivity(
            "mario.rossi",
            "LOGIN",
            "portal",
            "SUCCESS",
            Map.of("auth_method", "password+otp", "ip_prefix", "203.0.113.x"),
            null
        );

        logger.recordActivity(
            "mario.rossi",
            "EXPORT_REPORT",
            "finance/monthly",
            "DENIED",
            Map.of("reason", "missing_role"),
            null
        );
    }

    public static void demoPythonBridge() throws Exception {
        PythonMonitorClient client = new PythonMonitorClient("127.0.0.1", 8787);
        client.sendEvent(
            "mario.rossi",
            "LOGIN",
            "portal",
            "SUCCESS",
            Map.of("auth_method", "password+otp"),
            null
        );
    }
}
