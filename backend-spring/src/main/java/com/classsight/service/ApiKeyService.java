package com.classsight.service;

import com.classsight.security.SecureTokens;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class ApiKeyService {
    public static final Set<String> ALLOWED_SCOPES = Set.of("read:attendance", "read:students");
    private static final int PREFIX_LENGTH = 15;
    private static final int MAX_BUCKETS = 10000;

    private final JdbcTemplate jdbc;
    private final ConcurrentHashMap<Long, Window> requestWindows = new ConcurrentHashMap<>();

    public ApiKeyService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public CreatedKey create(Long tenantId, Long userId, String name, List<String> scopes) {
        if (name == null || name.isBlank() || name.length() > 120) throw new IllegalArgumentException("A key name is required");
        if (scopes == null || scopes.isEmpty() || scopes.stream().anyMatch(scope -> !ALLOWED_SCOPES.contains(scope))) {
            throw new IllegalArgumentException("Select one or more supported read scopes");
        }
        String secret = "cs_live_" + SecureTokens.generate();
        String prefix = secret.substring(0, PREFIX_LENGTH);
        String hash = SecureTokens.hash(secret);
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update((PreparedStatementCreator) connection -> {
            PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO api_keys (tenant_id, name, prefix, key_hash, scopes, created_by)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, new String[]{"id"});
            statement.setLong(1, tenantId);
            statement.setString(2, name.trim());
            statement.setString(3, prefix);
            statement.setString(4, hash);
            statement.setArray(5, connection.createArrayOf("text", scopes.stream().distinct().toArray()));
            statement.setLong(6, userId);
            return statement;
        }, keyHolder);
        return new CreatedKey(keyHolder.getKey().longValue(), secret, prefix, scopes.stream().distinct().toList());
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(Long tenantId) {
        return jdbc.query("""
                SELECT id, name, prefix, scopes, created_at, last_used_at, revoked_at
                FROM api_keys WHERE tenant_id = ? ORDER BY id DESC
                """, (rs, row) -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", rs.getLong("id"));
            item.put("name", rs.getString("name"));
            item.put("prefix", rs.getString("prefix"));
            item.put("scopes", Arrays.asList((String[]) rs.getArray("scopes").getArray()));
            item.put("createdAt", rs.getTimestamp("created_at").toInstant().toString());
            item.put("lastUsedAt", rs.getTimestamp("last_used_at") == null ? null : rs.getTimestamp("last_used_at").toInstant().toString());
            item.put("revokedAt", rs.getTimestamp("revoked_at") == null ? null : rs.getTimestamp("revoked_at").toInstant().toString());
            return item;
        }, tenantId);
    }

    @Transactional
    public void revoke(Long tenantId, Long keyId) {
        int changed = jdbc.update("""
                UPDATE api_keys SET revoked_at = COALESCE(revoked_at, now())
                WHERE tenant_id = ? AND id = ?
                """, tenantId, keyId);
        if (changed == 0) throw new com.classsight.exception.ResourceNotFoundException("API key not found");
    }

    @Transactional
    public ApiKeyContext authenticate(String rawKey) {
        if (rawKey == null || !rawKey.startsWith("cs_live_") || rawKey.length() < PREFIX_LENGTH) {
            throw new ApiKeyException(401, "Invalid API key");
        }
        String prefix = rawKey.substring(0, PREFIX_LENGTH);
        List<ApiKeyContext> candidates = jdbc.query("""
                SELECT id, tenant_id, key_hash, scopes FROM api_keys
                WHERE prefix = ? AND revoked_at IS NULL
                """, (rs, row) -> new ApiKeyContext(
                rs.getLong("id"), rs.getLong("tenant_id"), rs.getString("key_hash"),
                Arrays.asList((String[]) rs.getArray("scopes").getArray())), prefix);
        ApiKeyContext valid = candidates.stream()
                .filter(candidate -> SecureTokens.matches(rawKey, candidate.keyHash()))
                .findFirst().orElseThrow(() -> new ApiKeyException(401, "Invalid API key"));
        jdbc.update("UPDATE api_keys SET last_used_at = now() WHERE id = ? AND tenant_id = ?",
                valid.keyId(), valid.tenantId());
        return valid;
    }

    public boolean allowRequest(long keyId) {
        if (requestWindows.size() > MAX_BUCKETS) requestWindows.clear();
        long now = System.nanoTime();
        AtomicBoolean allowed = new AtomicBoolean(false);
        requestWindows.compute(keyId, (id, current) -> {
            Window active = current == null || now - current.startedNanos() >= TimeUnit.MINUTES.toNanos(1)
                    ? new Window(now, 0) : current;
            if (active.count() >= 120) return active;
            allowed.set(true);
            return new Window(active.startedNanos(), active.count() + 1);
        });
        return allowed.get();
    }

    @Transactional
    public void recordAccess(ApiKeyContext context, String route, int statusCode) {
        jdbc.update("""
                INSERT INTO api_key_access_log (tenant_id, api_key_id, route, status_code)
                VALUES (?, ?, ?, ?)
                """, context.tenantId(), context.keyId(), route, statusCode);
    }

    public record CreatedKey(Long id, String key, String prefix, List<String> scopes) {}
    public record ApiKeyContext(Long keyId, Long tenantId, String keyHash, List<String> scopes) {}
    public static class ApiKeyException extends RuntimeException {
        private final int status;
        public ApiKeyException(int status, String message) { super(message); this.status = status; }
        public int status() { return status; }
    }
    private record Window(long startedNanos, int count) {}
}
