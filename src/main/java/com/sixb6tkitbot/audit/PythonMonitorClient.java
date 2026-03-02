package com.sixb6tkitbot.audit;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Java integration client for the Python SOC 2 monitor service.
 *
 * Endpoint: POST http://127.0.0.1:8787/api/v1/events
 */
public final class PythonMonitorClient {
    private static final Logger LOG = Logger.getLogger(PythonMonitorClient.class.getName());

    private final HttpClient httpClient;
    private final URI endpoint;
    private final String token;
    private final int maxRetries;
    private final long initialBackoffMillis;

    public PythonMonitorClient(String host, int port) {
        this(
            host,
            port,
            System.getenv().getOrDefault("SOC2_MONITOR_INGEST_TOKEN", ""),
            3,
            Duration.ofMillis(250)
        );
    }

    public PythonMonitorClient(String host, int port, String token) {
        this(host, port, token, 3, Duration.ofMillis(250));
    }

    public PythonMonitorClient(
        String host,
        int port,
        String token,
        int maxRetries,
        Duration initialBackoff
    ) {
        if (port < 1 || port > 65535) throw new IllegalArgumentException("port must be 1..65535");
        if (maxRetries < 0) throw new IllegalArgumentException("maxRetries must be >= 0");
        if (initialBackoff.isNegative() || initialBackoff.isZero()) {
            throw new IllegalArgumentException("initialBackoff must be > 0");
        }
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();
        this.endpoint = URI.create("http://" + host + ":" + port + "/api/v1/events");
        this.token = token == null ? "" : token;
        this.maxRetries = maxRetries;
        this.initialBackoffMillis = initialBackoff.toMillis();
    }

    public void sendEvent(
        String userId,
        String action,
        String resource,
        String outcome,
        Map<String, String> metadata,
        String correlationId
    ) throws IOException, InterruptedException {
        validate(userId, action, resource, outcome);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("user_id", userId);
        payload.put("action", action);
        payload.put("resource", resource);
        payload.put("outcome", outcome);
        payload.put("metadata", metadata == null ? Map.of() : metadata);
        payload.put(
            "correlation_id",
            (correlationId == null || correlationId.isBlank()) ? UUID.randomUUID().toString() : correlationId
        );

        byte[] body = toCanonicalJson(payload).getBytes(StandardCharsets.UTF_8);
        long backoff = initialBackoffMillis;
        int attempts = 0;
        while (true) {
            attempts++;
            try {
                sendOnce(body);
                return;
            } catch (NonRetriableException e) {
                // Client errors (4xx) are not retried.
                throw e;
            } catch (IOException e) {
                if (attempts > maxRetries + 1) {
                    throw e;
                }
                // Retry with exponential backoff for transient failures.
                LOG.log(
                    Level.WARNING,
                    "Send attempt {0} failed. Retrying in {1}ms. Reason: {2}",
                    new Object[] {attempts, backoff, e.getMessage()}
                );
                Thread.sleep(backoff);
                backoff = Math.min(backoff * 2, 5000);
            }
        }
    }

    private void sendOnce(byte[] body) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(endpoint)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .timeout(Duration.ofSeconds(5))
            .POST(HttpRequest.BodyPublishers.ofByteArray(body))
            .build();
        if (!token.isBlank()) {
            request = HttpRequest.newBuilder(endpoint)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("X-Monitor-Token", token)
                .timeout(Duration.ofSeconds(5))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        }

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        int statusCode = response.statusCode();
        if (statusCode >= 200 && statusCode < 300) {
            return;
        }

        String message = "Python monitor rejected event. HTTP " + statusCode + " body=" + response.body();
        if (statusCode == 400 || statusCode == 401 || statusCode == 403 || statusCode == 404 || statusCode == 422) {
            LOG.log(Level.WARNING, message);
            throw new NonRetriableException(message);
        }
        throw new IOException(message);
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

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String toCanonicalJson(Map<String, ?> map) {
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        boolean first = true;
        for (Map.Entry<String, ?> entry : map.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append(quote(entry.getKey())).append(':').append(encodeValue(entry.getValue()));
        }
        sb.append('}');
        return sb.toString();
    }

    private static String encodeValue(Object value) {
        if (value == null) return "null";
        if (value instanceof String s) return quote(s);
        if (value instanceof Number || value instanceof Boolean) return value.toString();
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> cast = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                cast.put(Objects.toString(entry.getKey(), ""), entry.getValue());
            }
            return toCanonicalJson(cast);
        }
        return quote(value.toString());
    }

    private static String quote(String value) {
        return "\""
            + value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t")
            + "\"";
    }

    private static final class NonRetriableException extends IOException {
        NonRetriableException(String message) {
            super(message);
        }
    }
}
