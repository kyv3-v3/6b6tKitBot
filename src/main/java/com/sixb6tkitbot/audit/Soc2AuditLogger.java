package com.sixb6tkitbot.audit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * Lightweight SOC 2-friendly audit logger.
 *
 * This records explicit business activity (for compliance and traceability),
 * not covert user surveillance.
 */
public final class Soc2AuditLogger {
    private static final String GENESIS_HASH = "GENESIS";
    private static final Logger OP_LOG = Logger.getLogger(Soc2AuditLogger.class.getName());

    private final Path auditFile;
    private final String appName;
    private final String userSalt;
    private final ReentrantLock lock = new ReentrantLock();
    private volatile String lastHash = GENESIS_HASH;

    public Soc2AuditLogger(Path logDir, String appName, String userSalt) throws IOException {
        this.auditFile = logDir.resolve("activity-audit.jsonl");
        this.appName = Objects.requireNonNull(appName, "appName");
        this.userSalt = userSalt == null ? "" : userSalt;
        Files.createDirectories(logDir);
        configureOperationalLogger(logDir);
    }

    public AuditEvent recordActivity(
        String rawUserId,
        String action,
        String resource,
        String outcome,
        Map<String, String> metadata,
        String correlationId
    ) throws IOException {
        validate(rawUserId, action, resource, outcome);

        String eventId = UUID.randomUUID().toString();
        String correlation = (correlationId == null || correlationId.isBlank())
            ? UUID.randomUUID().toString()
            : correlationId;

        Map<String, String> safeMetadata = sanitize(metadata);
        String userRef = hashHex(userSalt + ":" + rawUserId).substring(0, 20);
        Instant now = Instant.now();

        lock.lock();
        try {
            Map<String, Object> core = new LinkedHashMap<>();
            core.put("event_id", eventId);
            core.put("timestamp_utc", now.toString());
            core.put("app_name", appName);
            core.put("user_ref", userRef);
            core.put("action", action);
            core.put("resource", resource);
            core.put("outcome", outcome);
            core.put("correlation_id", correlation);
            core.put("metadata", safeMetadata);

            String coreJson = toCanonicalJson(core);
            String eventHash = hashHex(lastHash + ":" + coreJson);

            Map<String, Object> finalEvent = new LinkedHashMap<>(core);
            finalEvent.put("previous_hash", lastHash);
            finalEvent.put("event_hash", eventHash);

            Files.writeString(
                auditFile,
                toCanonicalJson(finalEvent) + System.lineSeparator(),
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND
            );
            lastHash = eventHash;

            OP_LOG.info(() -> "Audit event recorded action=" + action + " resource=" + resource + " outcome=" + outcome + " eventId=" + eventId);

            return new AuditEvent(
                eventId,
                now,
                appName,
                userRef,
                action,
                resource,
                outcome,
                correlation,
                safeMetadata,
                (String) finalEvent.get("previous_hash"),
                eventHash
            );
        } catch (IOException e) {
            OP_LOG.log(Level.SEVERE, "Failed to write audit event", e);
            throw e;
        } finally {
            lock.unlock();
        }
    }

    private static void validate(String userId, String action, String resource, String outcome) {
        if (isBlank(userId)) throw new IllegalArgumentException("userId is required");
        if (isBlank(action)) throw new IllegalArgumentException("action is required");
        if (isBlank(resource)) throw new IllegalArgumentException("resource is required");
        if (isBlank(outcome)) throw new IllegalArgumentException("outcome is required");
        if (action.length() > 64) throw new IllegalArgumentException("action must be <= 64 chars");
        if (resource.length() > 200) throw new IllegalArgumentException("resource must be <= 200 chars");
        if (outcome.length() > 32) throw new IllegalArgumentException("outcome must be <= 32 chars");
    }

    private static Map<String, String> sanitize(Map<String, String> metadata) {
        if (metadata == null || metadata.isEmpty()) return Map.of();
        Map<String, String> cleaned = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : metadata.entrySet()) {
            String key = entry.getKey() == null ? "" : entry.getKey().trim();
            if (key.isEmpty()) continue;
            String normalized = key.toLowerCase();
            if (
                normalized.equals("password")
                    || normalized.equals("passwd")
                    || normalized.equals("token")
                    || normalized.equals("secret")
                    || normalized.equals("ssn")
            ) {
                continue;
            }
            cleaned.put(key, Objects.toString(entry.getValue(), ""));
        }
        return cleaned;
    }

    private static void configureOperationalLogger(Path logDir) throws IOException {
        FileHandler fileHandler = new FileHandler(
            logDir.resolve("activity-operational.log").toString(),
            1_000_000,
            3,
            true
        );
        fileHandler.setEncoding(StandardCharsets.UTF_8.name());
        OP_LOG.setUseParentHandlers(false);
        if (OP_LOG.getHandlers().length == 0) {
            OP_LOG.addHandler(fileHandler);
        }
    }

    private static String toCanonicalJson(Map<String, ?> map) {
        return "{"
            + map.entrySet().stream()
                .sorted(Comparator.comparing(Map.Entry::getKey))
                .map(e -> quote(e.getKey()) + ":" + encodeValue(e.getValue()))
                .collect(Collectors.joining(","))
            + "}";
    }

    private static String encodeValue(Object value) {
        if (value == null) return "null";
        if (value instanceof String s) return quote(s);
        if (value instanceof Number || value instanceof Boolean) return value.toString();
        if (value instanceof Map<?, ?> mapValue) {
            Map<String, Object> cast = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : mapValue.entrySet()) {
                cast.put(Objects.toString(e.getKey(), ""), e.getValue());
            }
            return toCanonicalJson(cast);
        }
        return quote(value.toString());
    }

    private static String quote(String value) {
        return "\"" + value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t") + "\"";
    }

    private static String hashHex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
