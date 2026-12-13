package com.classsight.controller;

import com.classsight.security.TenantContext;
import com.classsight.service.ApiKeyService;
import com.classsight.service.PlanViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
public class ApiKeyController {
    private final ApiKeyService apiKeys;
    private final JdbcTemplate jdbc;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.classsight.service.PlanGuard planGuard;

    private void requireApiKeyFeature() {
        if (planGuard != null) planGuard.requireFeature("FT25");
    }

    public ApiKeyController(ApiKeyService apiKeys, JdbcTemplate jdbc) {
        this.apiKeys = apiKeys;
        this.jdbc = jdbc;
    }

    @PostMapping("/admin/api-keys")
    public ResponseEntity<?> createKey(@RequestBody CreateKeyRequest body, Authentication authentication) {
        requireApiKeyFeature();
        UserRef ref = jdbc.query("""
                SELECT id, tenant_id FROM users WHERE username = ?
                """, rs -> rs.next() ? new UserRef(rs.getLong("id"), rs.getLong("tenant_id")) : null,
                authentication.getName());
        if (ref == null || !ref.tenantId().equals(TenantContext.requireTenantId())) {
            throw new ApiKeyService.ApiKeyException(403, "API key creation denied");
        }
        ApiKeyService.CreatedKey created = apiKeys.create(ref.tenantId(), ref.userId(),
                body.name(), body.scopes());
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "id", created.id(), "key", created.key(), "prefix", created.prefix(),
                "scopes", created.scopes(), "message", "Copy this key now; it will not be displayed again."));
    }

    @GetMapping("/admin/api-keys")
    public List<Map<String, Object>> listKeys() {
        requireApiKeyFeature();
        return apiKeys.list(TenantContext.requireTenantId());
    }

    @DeleteMapping("/admin/api-keys/{id}")
    public ResponseEntity<Void> revokeKey(@PathVariable Long id) {
        requireApiKeyFeature();
        apiKeys.revoke(TenantContext.requireTenantId(), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/v1/external/students")
    public ResponseEntity<?> externalStudents(@RequestHeader(value = "X-API-Key", required = false) String key,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "100") int size) {
        ApiKeyService.ApiKeyContext context = requireKey(key, "read:students", "/api/v1/external/students");
        validatePage(page, size);
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE tenant_id = ?",
                Long.class, context.tenantId());
        List<Map<String, Object>> content = jdbc.query("""
                SELECT id, roll_number, first_name, last_name, class_section_id, active
                FROM students WHERE tenant_id = ?
                ORDER BY id LIMIT ? OFFSET ?
                """, (rs, row) -> {
            Map<String, Object> student = new LinkedHashMap<>();
            student.put("id", rs.getLong("id"));
            student.put("rollNumber", rs.getString("roll_number"));
            student.put("name", (rs.getString("first_name") + " " + rs.getString("last_name")).trim());
            student.put("classSectionId", rs.getLong("class_section_id"));
            student.put("active", rs.getBoolean("active"));
            return student;
        }, context.tenantId(), size, (long) page * size);
        apiKeys.recordAccess(context, "/api/v1/external/students", 200);
        return ResponseEntity.ok(Map.of("content", content, "page", page, "size", size,
                "totalElements", total == null ? 0L : total));
    }

    @GetMapping("/api/v1/external/attendance")
    public ResponseEntity<?> externalAttendance(@RequestHeader(value = "X-API-Key", required = false) String key,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "100") int size) {
        ApiKeyService.ApiKeyContext context = requireKey(key, "read:attendance", "/api/v1/external/attendance");
        validatePage(page, size);
        Long total = jdbc.queryForObject("""
                SELECT COUNT(*) FROM attendance_records r
                JOIN attendance_sessions a ON a.id = r.session_id AND a.tenant_id = r.tenant_id
                WHERE r.tenant_id = ? AND a.status = 'FINALIZED'
                """, Long.class, context.tenantId());
        List<Map<String, Object>> content = jdbc.query("""
                SELECT r.id AS record_id, r.student_id, s.roll_number, r.status,
                       a.started_at, sub.code AS subject_code
                FROM attendance_records r
                JOIN attendance_sessions a ON a.id = r.session_id AND a.tenant_id = r.tenant_id
                JOIN students s ON s.id = r.student_id AND s.tenant_id = r.tenant_id
                LEFT JOIN subjects sub ON sub.id = a.subject_id AND sub.tenant_id = r.tenant_id
                WHERE r.tenant_id = ? AND a.status = 'FINALIZED'
                ORDER BY a.started_at DESC, r.id DESC LIMIT ? OFFSET ?
                """, (rs, row) -> {
            Map<String, Object> record = new LinkedHashMap<>();
            record.put("recordId", rs.getLong("record_id"));
            record.put("studentId", rs.getLong("student_id"));
            record.put("rollNumber", rs.getString("roll_number"));
            record.put("status", rs.getString("status"));
            record.put("date", rs.getTimestamp("started_at") == null
                    ? null : rs.getTimestamp("started_at").toInstant().toString());
            record.put("subjectCode", rs.getString("subject_code"));
            return record;
        }, context.tenantId(), size, (long) page * size);
        apiKeys.recordAccess(context, "/api/v1/external/attendance", 200);
        return ResponseEntity.ok(Map.of("content", content, "page", page, "size", size,
                "totalElements", total == null ? 0L : total));
    }

    @ExceptionHandler(ApiKeyService.ApiKeyException.class)
    public ResponseEntity<?> invalidKey(ApiKeyService.ApiKeyException ex) {
        return ResponseEntity.status(ex.status()).body(Map.of("error", ex.getMessage()));
    }

    private ApiKeyService.ApiKeyContext requireKey(String rawKey, String scope, String route) {
        ApiKeyService.ApiKeyContext context = apiKeys.authenticate(rawKey);
        if (planGuard != null) {
            try {
                TenantContext.callWithTenant(context.tenantId(), () -> {
                    planGuard.requireFeature("FT25");
                    return null;
                });
            } catch (PlanViolationException denied) {
                apiKeys.recordAccess(context, route, 403);
                throw new ApiKeyService.ApiKeyException(403, "API keys are not included in the current plan");
            }
        }
        if (!context.scopes().contains(scope)) {
            apiKeys.recordAccess(context, route, 403);
            throw new ApiKeyService.ApiKeyException(403, "API key lacks the required scope");
        }
        if (!apiKeys.allowRequest(context.keyId())) {
            apiKeys.recordAccess(context, route, 429);
            throw new ApiKeyService.ApiKeyException(429, "API key rate limit exceeded");
        }
        return context;
    }

    private static void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 200) {
            throw new ApiKeyService.ApiKeyException(400, "page must be nonnegative and size between 1 and 200");
        }
    }

    public record CreateKeyRequest(String name, List<String> scopes) {}
    private record UserRef(Long userId, Long tenantId) {}
}
