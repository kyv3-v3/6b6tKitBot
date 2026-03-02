package com.sixb6tkitbot.audit;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable SOC 2 audit event model.
 *
 * Keep metadata privacy-safe. Do not place secrets in metadata.
 */
public record AuditEvent(
    String eventId,
    Instant timestampUtc,
    String appName,
    String userRef,
    String action,
    String resource,
    String outcome,
    String correlationId,
    Map<String, String> metadata,
    String previousHash,
    String eventHash
) {
    public AuditEvent {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(timestampUtc, "timestampUtc");
        Objects.requireNonNull(appName, "appName");
        Objects.requireNonNull(userRef, "userRef");
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(resource, "resource");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(correlationId, "correlationId");
        Objects.requireNonNull(metadata, "metadata");
        Objects.requireNonNull(previousHash, "previousHash");
        Objects.requireNonNull(eventHash, "eventHash");
    }

    public static String newId() {
        return UUID.randomUUID().toString();
    }
}
