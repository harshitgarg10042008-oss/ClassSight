package com.classsight.service;

import com.classsight.exception.ResourceNotFoundException;
import com.classsight.service.crypto.EnvelopeCipher;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class WebhookDeliveryService {
    public static final Set<String> SUPPORTED_EVENTS = Set.of(
            "attendance.finalized", "attendance.overridden", "student.consent_withdrawn");
    private static final int MAX_ATTEMPTS = 8;

    private final JdbcTemplate jdbc;
    private final EnvelopeCipher cipher;
    private final ObjectMapper objectMapper;
    private final WebhookUrlPolicy urlPolicy;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public WebhookDeliveryService(JdbcTemplate jdbc, EnvelopeCipher cipher, ObjectMapper objectMapper,
                                  WebhookUrlPolicy urlPolicy, Clock clock) {
        this.jdbc = jdbc;
        this.cipher = cipher;
        this.objectMapper = objectMapper;
        this.urlPolicy = urlPolicy;
        this.clock = clock;
    }

    @Transactional
    public CreatedWebhook create(Long tenantId, String name, String url, List<String> requestedEvents) {
        if (name == null || name.isBlank() || name.length() > 120) {
            throw new IllegalArgumentException("A webhook name is required");
        }
        urlPolicy.validate(url);
        List<String> events = validateEvents(requestedEvents);
        byte[] raw = new byte[32];
        random.nextBytes(raw);
        String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        EnvelopeCipher.EncryptedPayload encrypted = cipher.encrypt(secret.getBytes(StandardCharsets.UTF_8));
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update((PreparedStatementCreator) connection -> {
            PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO webhook_endpoints
                        (tenant_id, name, url, secret_ciphertext, secret_nonce, secret_key_id, events)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, new String[]{"id"});
            statement.setLong(1, tenantId);
            statement.setString(2, name.trim());
            statement.setString(3, url.trim());
            statement.setBytes(4, encrypted.ciphertext());
            statement.setBytes(5, encrypted.nonce());
            statement.setString(6, encrypted.keyId());
            statement.setArray(7, connection.createArrayOf("text", events.toArray()));
            return statement;
        }, keyHolder);
        Long id = keyHolder.getKey().longValue();
        return new CreatedWebhook(id, secret);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(Long tenantId) {
        return jdbc.query("""
                SELECT id, name, url, events, active, created_at, updated_at
                FROM webhook_endpoints WHERE tenant_id = ? ORDER BY id DESC
                """, (rs, row) -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", rs.getLong("id"));
            item.put("name", rs.getString("name"));
            item.put("url", rs.getString("url"));
            item.put("events", asStringList(rs.getArray("events")));
            item.put("active", rs.getBoolean("active"));
            item.put("createdAt", rs.getTimestamp("created_at").toInstant().toString());
            item.put("updatedAt", rs.getTimestamp("updated_at").toInstant().toString());
            return item;
        }, tenantId);
    }

    @Transactional
    public void update(Long tenantId, long endpointId, String url, List<String> events, Boolean active) {
        Map<String, Object> current = endpoint(tenantId, endpointId);
        String effectiveUrl = url == null ? (String) current.get("url") : url;
        List<String> effectiveEvents = events == null
                ? (List<String>) current.get("events") : validateEvents(events);
        urlPolicy.validate(effectiveUrl);
        jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection -> {
            try (PreparedStatement statement = connection.prepareStatement(active == null
                    ? "UPDATE webhook_endpoints SET url = ?, events = ?, updated_at = ? WHERE tenant_id = ? AND id = ?"
                    : "UPDATE webhook_endpoints SET url = ?, events = ?, active = ?, updated_at = ? WHERE tenant_id = ? AND id = ?")) {
                statement.setString(1, effectiveUrl);
                statement.setArray(2, connection.createArrayOf("text", effectiveEvents.toArray()));
                int offset = 3;
                if (active != null) statement.setBoolean(offset++, active);
                statement.setTimestamp(offset++, java.sql.Timestamp.valueOf(now()));
                statement.setLong(offset++, tenantId);
                statement.setLong(offset, endpointId);
                statement.executeUpdate();
            }
            return null;
        });
    }

    @Transactional
    public String rotateSecret(Long tenantId, long endpointId) {
        endpoint(tenantId, endpointId);
        byte[] raw = new byte[32];
        random.nextBytes(raw);
        String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        EnvelopeCipher.EncryptedPayload encrypted = cipher.encrypt(secret.getBytes(StandardCharsets.UTF_8));
        jdbc.update("""
                UPDATE webhook_endpoints
                SET secret_ciphertext = ?, secret_nonce = ?, secret_key_id = ?, updated_at = ?
                WHERE tenant_id = ? AND id = ?
                """, encrypted.ciphertext(), encrypted.nonce(), encrypted.keyId(), now(), tenantId, endpointId);
        return secret;
    }

    @Transactional
    public void delete(Long tenantId, long endpointId) {
        if (jdbc.update("DELETE FROM webhook_endpoints WHERE tenant_id = ? AND id = ?", tenantId, endpointId) == 0) {
            throw new ResourceNotFoundException("Webhook endpoint not found");
        }
    }

    @Transactional
    public long ping(Long tenantId, long endpointId) {
        endpoint(tenantId, endpointId);
        return enqueue(tenantId, endpointId, "webhook.test", Map.of(
                "event", "webhook.test", "occurredAt", clock.instant().toString(), "data", Map.of("ping", true)));
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> deliveries(Long tenantId, long endpointId) {
        endpoint(tenantId, endpointId);
        return jdbc.query("""
                SELECT id, event_name, status, attempts, response_code, next_retry_at,
                       last_error, created_at, delivered_at
                FROM webhook_deliveries
                WHERE tenant_id = ? AND endpoint_id = ?
                ORDER BY id DESC LIMIT 100
                """, (rs, row) -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", rs.getLong("id"));
            item.put("event", rs.getString("event_name"));
            item.put("status", rs.getString("status"));
            item.put("attempts", rs.getInt("attempts"));
            item.put("responseCode", (Integer) rs.getObject("response_code"));
            item.put("nextRetryAt", rs.getTimestamp("next_retry_at") == null ? null : rs.getTimestamp("next_retry_at").toInstant().toString());
            item.put("lastError", rs.getString("last_error"));
            item.put("createdAt", rs.getTimestamp("created_at").toInstant().toString());
            item.put("deliveredAt", rs.getTimestamp("delivered_at") == null ? null : rs.getTimestamp("delivered_at").toInstant().toString());
            return item;
        }, tenantId, endpointId);
    }

    @Transactional
    public int emit(Long tenantId, String eventName, Map<String, Object> data) {
        if (!SUPPORTED_EVENTS.contains(eventName)) return 0;
        List<Long> endpointIds = jdbc.queryForList("""
                SELECT id FROM webhook_endpoints
                WHERE tenant_id = ? AND active = TRUE AND ? = ANY(events)
                """, Long.class, tenantId, eventName);
        Map<String, Object> body = Map.of("event", eventName, "occurredAt", clock.instant().toString(), "data", data);
        endpointIds.forEach(id -> enqueue(tenantId, id, eventName, body));
        return endpointIds.size();
    }

    @Transactional
    public long enqueue(Long tenantId, long endpointId, String eventName, Map<String, Object> payload) {
        Map<String, Object> endpoint = endpoint(tenantId, endpointId);
        if (!Boolean.TRUE.equals(endpoint.get("active"))) {
            throw new IllegalArgumentException("Webhook endpoint is inactive");
        }
        final String json;
        try {
            json = objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Webhook payload cannot be serialized", e);
        }
        return jdbc.queryForObject("""
                INSERT INTO webhook_deliveries (tenant_id, endpoint_id, event_name, payload, status)
                VALUES (?, ?, ?, ?::jsonb, 'PENDING') RETURNING id
                """, Long.class, tenantId, endpointId, eventName, json);
    }

    @Scheduled(fixedDelayString = "${app.webhooks.worker-interval-ms:5000}")
    public void processDueDeliveries() {
        LocalDateTime current = now();
        List<Long> ids = jdbc.queryForList("""
                SELECT id FROM webhook_deliveries
                WHERE status IN ('PENDING', 'RETRY')
                  AND (next_retry_at IS NULL OR next_retry_at <= ?)
                ORDER BY created_at ASC LIMIT 25
                """, Long.class, current);
        ids.forEach(this::deliver);
    }

    public void deliver(long deliveryId) {
        Delivery delivery = jdbc.query("""
                SELECT d.id, d.tenant_id, d.endpoint_id, d.event_name, d.payload::text AS payload,
                       d.attempts, e.url, e.active, e.secret_ciphertext, e.secret_nonce, e.secret_key_id
                FROM webhook_deliveries d
                JOIN webhook_endpoints e ON e.id = d.endpoint_id AND e.tenant_id = d.tenant_id
                WHERE d.id = ? AND d.status IN ('PENDING', 'RETRY')
                """, rs -> rs.next() ? new Delivery(
                rs.getLong("id"), rs.getLong("tenant_id"), rs.getLong("endpoint_id"),
                rs.getString("event_name"), rs.getString("payload"), rs.getInt("attempts"),
                rs.getString("url"), rs.getBoolean("active"), rs.getBytes("secret_ciphertext"),
                rs.getBytes("secret_nonce"), rs.getString("secret_key_id")) : null, deliveryId);
        if (delivery == null) return;

        int attempt = delivery.attempts() + 1;
        Integer responseCode = null;
        String error = null;
        boolean delivered = false;
        try {
            if (!delivery.active()) throw new IllegalStateException("endpoint inactive");
            urlPolicy.validate(delivery.url());
            byte[] key = cipher.decrypt(delivery.secretCiphertext(), delivery.secretNonce(), delivery.secretKeyId());
            long timestamp = clock.instant().getEpochSecond();
            String signature = signature(key, timestamp, delivery.payload());
            HttpURLConnection connection = (HttpURLConnection) URI.create(delivery.url()).toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(5000);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("X-ClassSight-Event", delivery.eventName());
            connection.setRequestProperty("X-ClassSight-Delivery", Long.toString(delivery.id()));
            connection.setRequestProperty("X-ClassSight-Timestamp", Long.toString(timestamp));
            connection.setRequestProperty("X-ClassSight-Signature", "t=" + timestamp + ",v1=" + signature);
            byte[] body = delivery.payload().getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(body.length);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(body);
            }
            responseCode = connection.getResponseCode();
            delivered = responseCode >= 200 && responseCode < 300;
            connection.disconnect();
        } catch (Exception ex) {
            error = ex instanceof IllegalArgumentException ? "URL policy rejected target" : "Delivery failed";
        }

        if (delivered) {
            jdbc.update("""
                    UPDATE webhook_deliveries SET attempts = ?, status = 'DELIVERED', response_code = ?,
                        next_retry_at = NULL, last_error = NULL, delivered_at = ? WHERE id = ?
                    """, attempt, responseCode, now(), deliveryId);
            return;
        }
        boolean exhausted = attempt >= MAX_ATTEMPTS;
        long backoffSeconds = Math.min(3600L, 5L << Math.min(attempt - 1, 9));
        jdbc.update("""
                UPDATE webhook_deliveries SET attempts = ?, status = ?, response_code = ?,
                    next_retry_at = ?, last_error = ? WHERE id = ?
                """, attempt, exhausted ? "FAILED" : "RETRY",
                responseCode, exhausted ? null : now().plusSeconds(backoffSeconds),
                error == null ? "Receiver returned a non-2xx response" : error, deliveryId);
    }

    public static String signature(byte[] secret, long timestamp, String exactBody) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((timestamp + "." + exactBody).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("HMAC-SHA256 is unavailable", ex);
        }
    }

    private Map<String, Object> endpoint(Long tenantId, long endpointId) {
        List<Map<String, Object>> rows = jdbc.query("""
                SELECT id, name, url, events, active FROM webhook_endpoints
                WHERE tenant_id = ? AND id = ?
                """, (rs, row) -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", rs.getLong("id"));
            item.put("name", rs.getString("name"));
            item.put("url", rs.getString("url"));
            item.put("events", asStringList(rs.getArray("events")));
            item.put("active", rs.getBoolean("active"));
            return item;
        }, tenantId, endpointId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Webhook endpoint not found");
        return rows.get(0);
    }

    private static List<String> validateEvents(List<String> events) {
        if (events == null || events.isEmpty() || events.stream().anyMatch(event -> !SUPPORTED_EVENTS.contains(event))) {
            throw new IllegalArgumentException("At least one supported webhook event is required");
        }
        return events.stream().distinct().toList();
    }

    private static List<String> asStringList(java.sql.Array array) throws SQLException {
        return array == null ? List.of() : Arrays.asList((String[]) array.getArray());
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    public record CreatedWebhook(Long id, String secret) {}
    private record Delivery(long id, long tenantId, long endpointId, String eventName, String payload,
                           int attempts, String url, boolean active, byte[] secretCiphertext,
                           byte[] secretNonce, String secretKeyId) {}
}
