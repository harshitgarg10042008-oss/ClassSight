package com.classsight.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Platform-owner console aggregates. All queries are native SQL on purpose:
 * tenant-scoped repositories filter to the request tenant (PLATFORM_OWNER sees
 * the -1 sentinel), while the owner console must see every tenant. Responses
 * contain institutional counts and billing only — never student names, photos
 * or face data.
 */
@Service
public class OwnerConsoleService {

    private static final String DERIVED_STATUS = """
            CASE
              WHEN s.status = 'CANCELED' THEN 'EXPIRED'
              WHEN COALESCE(s.period_end,
                    CASE WHEN s.status = 'TRIAL'
                         THEN COALESCE(s.created_at, t.created_at) + interval '14 days' END) < now()
                THEN 'EXPIRED'
              WHEN s.id IS NULL AND (
                    EXISTS (SELECT 1 FROM subscriptions sd WHERE sd.tenant_id = t.id AND sd.deleted_at IS NOT NULL)
                    OR EXISTS (SELECT 1 FROM trash_items ti WHERE ti.entity_type = 'PILOT' AND ti.tenant_id = t.id AND ti.status IN ('TRASHED', 'PURGED'))
                   ) THEN 'EXPIRED'
              WHEN s.id IS NULL THEN
                CASE WHEN t.created_at > now() - interval '14 days' THEN 'PILOT' ELSE 'EXPIRED' END
              WHEN s.status = 'TRIAL' THEN 'PILOT'
              ELSE 'ACTIVE'
            END
            """;

    @PersistenceContext
    private EntityManager em;

    @Value("${face-service.url:http://localhost:8000}")
    private String faceServiceUrl;

    @Value("${face-service.api-key:}")
    private String faceServiceKey;

    @Value("${spring.rabbitmq.host:localhost}")
    private String rabbitHost;

    @Value("${spring.rabbitmq.port:5672}")
    private int rabbitPort;

    @Value("${attendance.capture.backend:local}")
    private String captureBackend;

    @Value("${attendance.capture.storage-path:./data/captures}")
    private String captureStoragePath;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2)).build();

    // ── Overview ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Map<String, Object> overview() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("institutions", scalarLong("SELECT count(*) FROM tenants WHERE deleted_at IS NULL"));
        m.put("activePilots", scalarLong("""
                SELECT count(*) FROM tenants t
                LEFT JOIN subscriptions s ON s.tenant_id = t.id AND s.deleted_at IS NULL
                WHERE t.deleted_at IS NULL AND (%s) = 'PILOT'
                """.formatted(DERIVED_STATUS)));
        m.put("payingPlans", scalarLong("""
                SELECT count(*) FROM tenants t
                LEFT JOIN subscriptions s ON s.tenant_id = t.id AND s.deleted_at IS NULL
                WHERE t.deleted_at IS NULL AND (%s) = 'ACTIVE'
                """.formatted(DERIVED_STATUS)));
        m.put("totalStudents", scalarLong("SELECT count(*) FROM students WHERE active AND deleted_at IS NULL"));
        m.put("totalFaculty", scalarLong("""
                SELECT count(*) FROM users
                WHERE role IN ('TEACHER','HOD','INSTITUTION_ADMIN') AND deleted_at IS NULL
                """));
        return m;
    }

    // ── Institutions ────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Map<String, Object> institutions(String plan, String status, String city,
                                            String state, String type, String q,
                                            int page, int size) {
        StringBuilder where = new StringBuilder("WHERE t.deleted_at IS NULL");
        List<Object> params = new ArrayList<>();
        if (plan != null && !plan.isBlank()) {
            where.append(" AND COALESCE(s.plan_key, t.plan_key) = ?");
            params.add(plan.trim());
        }
        if (status != null && !status.isBlank()) {
            where.append(" AND (").append(DERIVED_STATUS).append(") = ?");
            params.add(status.trim().toUpperCase());
        }
        if (city != null && !city.isBlank()) {
            where.append(" AND t.city ILIKE ?");
            params.add("%" + city.trim() + "%");
        }
        if (state != null && !state.isBlank()) {
            where.append(" AND t.state ILIKE ?");
            params.add("%" + state.trim() + "%");
        }
        if (type != null && !type.isBlank()) {
            where.append(" AND t.institution_type = ?");
            params.add(type.trim().toLowerCase());
        }
        if (q != null && !q.isBlank()) {
            where.append(" AND (t.name ILIKE ? OR t.slug ILIKE ?)");
            String like = "%" + q.trim() + "%";
            params.add(like);
            params.add(like);
        }

        String from = """
                FROM tenants t
                LEFT JOIN subscriptions s ON s.tenant_id = t.id AND s.deleted_at IS NULL
                """ + where;

        long total = scalarLong("SELECT count(*) " + from, params.toArray());

        String sql = """
                SELECT t.id, t.name, t.slug, t.status, t.institution_type, t.city, t.state,
                       t.created_at,
                       COALESCE(s.plan_key, t.plan_key) AS effective_plan,
                       s.status AS sub_status, s.period_end,
                       (%s) AS derived_status,
                       (SELECT count(*) FROM students st WHERE st.tenant_id = t.id AND st.active AND st.deleted_at IS NULL) AS student_count,
                       (SELECT count(*) FROM users u WHERE u.tenant_id = t.id AND u.deleted_at IS NULL
                          AND u.role IN ('TEACHER','HOD','INSTITUTION_ADMIN')) AS faculty_count
                %s
                ORDER BY t.created_at DESC
                LIMIT ? OFFSET ?
                """.formatted(DERIVED_STATUS, from);
        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(size);
        pageParams.add(page * size);

        Query query = em.createNativeQuery(sql);
        for (int i = 0; i < pageParams.size(); i++) {
            query.setParameter(i + 1, pageParams.get(i));
        }
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();

        List<Map<String, Object>> items = new ArrayList<>();
        for (Object[] r : rows) {
            items.add(institutionRow(r));
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items);
        out.put("total", total);
        out.put("page", page);
        out.put("size", size);
        return out;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> institutionDetail(long tenantId) {
        Query q = em.createNativeQuery("""
                SELECT t.id, t.name, t.slug, t.status, t.institution_type, t.city, t.state,
                       t.created_at, t.updated_at, t.plan_key,
                       s.id, s.plan_key, s.status, s.period_start, s.period_end, s.created_at
                FROM tenants t
                LEFT JOIN subscriptions s ON s.tenant_id = t.id AND s.deleted_at IS NULL
                WHERE t.id = ? AND t.deleted_at IS NULL
                """);
        q.setParameter(1, tenantId);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = q.getResultList();
        if (rows.isEmpty()) return null;
        Object[] r = rows.get(0);
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("id", num(r[0]));
        detail.put("name", str(r[1]));
        detail.put("slug", str(r[2]));
        detail.put("tenantStatus", str(r[3]));
        detail.put("institutionType", str(r[4]));
        detail.put("city", str(r[5]));
        detail.put("state", str(r[6]));
        detail.put("createdAt", ts(r[7]));
        detail.put("updatedAt", ts(r[8]));
        detail.put("planKey", str(r[11] != null ? r[11] : r[9]));
        if (r[10] != null) {
            Map<String, Object> sub = new LinkedHashMap<>();
            sub.put("id", num(r[10]));
            sub.put("planKey", str(r[11]));
            sub.put("status", str(r[12]));
            sub.put("periodStart", ts(r[13]));
            sub.put("periodEnd", ts(r[14]));
            sub.put("createdAt", ts(r[15]));
            detail.put("subscription", sub);
        } else {
            detail.put("subscription", null);
        }
        detail.put("studentCount", scalarLong(
                "SELECT count(*) FROM students WHERE tenant_id = ? AND active AND deleted_at IS NULL", tenantId));
        detail.put("facultyCount", scalarLong(
                "SELECT count(*) FROM users WHERE tenant_id = ? AND deleted_at IS NULL AND role IN ('TEACHER','HOD','INSTITUTION_ADMIN')",
                tenantId));
        detail.put("derivedStatus", derivedStatusFor(tenantId));
        detail.put("bandStudents", bandForStudentCount((Long) detail.get("studentCount")));
        detail.put("pilotDaysLeft", pilotDaysLeft(tenantId));
        detail.put("lastActivityAt", lastActivity(tenantId));
        detail.put("payments", paymentsForTenant(tenantId));
        return detail;
    }

    // ── Payments ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Map<String, Object> payments(Long tenantId, int page, int size) {
        StringBuilder where = new StringBuilder("WHERE p.deleted_at IS NULL AND t.deleted_at IS NULL");
        List<Object> params = new ArrayList<>();
        if (tenantId != null) {
            where.append(" AND p.tenant_id = ?");
            params.add(tenantId);
        }
        long total = scalarLong("SELECT count(*) FROM payments p JOIN tenants t ON t.id = p.tenant_id " + where, params.toArray());
        String sql = """
                SELECT p.id, p.tenant_id, t.name, t.slug, p.plan_key, p.months, p.student_count,
                       p.amount_inr, p.currency, p.status, p.paid_at, p.created_at,
                       p.razorpay_order_id IS NOT NULL AS has_order
                FROM payments p
                JOIN tenants t ON t.id = p.tenant_id
                """ + where + " ORDER BY p.created_at DESC LIMIT ? OFFSET ?";
        List<Object> pp = new ArrayList<>(params);
        pp.add(size);
        pp.add(page * size);
        Query query = em.createNativeQuery(sql);
        for (int i = 0; i < pp.size(); i++) query.setParameter(i + 1, pp.get(i));
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        List<Map<String, Object>> items = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", num(r[0]));
            m.put("tenantId", num(r[1]));
            m.put("institutionName", str(r[2]));
            m.put("slug", str(r[3]));
            m.put("planKey", str(r[4]));
            m.put("months", num(r[5]));
            m.put("studentCount", num(r[6]));
            m.put("amountInr", r[7]);
            m.put("currency", str(r[8]));
            m.put("status", str(r[9]));
            m.put("paidAt", ts(r[10]));
            m.put("createdAt", ts(r[11]));
            // Razorpay checkout only exists in test mode today; invoices are manual.
            m.put("mode", Boolean.TRUE.equals(r[12]) ? "test" : "manual");
            items.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items);
        out.put("total", total);
        out.put("page", page);
        out.put("size", size);
        return out;
    }

    // ── Faculty & students (counts only, no personal data) ──────────────────

    @Transactional(readOnly = true)
    public List<Map<String, Object>> facultyAndStudents() {
        Query q = em.createNativeQuery("""
                SELECT t.id, t.name,
                       (SELECT count(*) FROM users u WHERE u.tenant_id = t.id AND u.deleted_at IS NULL
                          AND u.role IN ('TEACHER','HOD','INSTITUTION_ADMIN')) AS faculty,
                       (SELECT count(*) FROM students s WHERE s.tenant_id = t.id AND s.active AND s.deleted_at IS NULL) AS students
                FROM tenants t WHERE t.deleted_at IS NULL ORDER BY t.name
                """);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = q.getResultList();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("tenantId", num(r[0]));
            m.put("institutionName", str(r[1]));
            m.put("faculty", num(r[2]));
            m.put("students", num(r[3]));
            out.add(m);
        }
        return out;
    }

    // ── Pilots ──────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Map<String, Object>> pilots() {
        Query q = em.createNativeQuery("""
                SELECT t.id, t.name, t.slug, t.created_at,
                       COALESCE(s.plan_key, t.plan_key) AS plan_key,
                       s.created_at AS sub_created_at, s.period_end,
                       GREATEST(0, EXTRACT(EPOCH FROM (
                           COALESCE(s.period_end,
                               COALESCE(s.created_at, t.created_at) + interval '14 days') - now())
                       ) / 86400)::int AS days_left
                FROM tenants t
                LEFT JOIN subscriptions s ON s.tenant_id = t.id AND s.deleted_at IS NULL
                WHERE t.deleted_at IS NULL AND (%s) = 'PILOT'
                ORDER BY t.created_at DESC
                """.formatted(DERIVED_STATUS));
        @SuppressWarnings("unchecked")
        List<Object[]> rows = q.getResultList();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("tenantId", num(r[0]));
            m.put("institutionName", str(r[1]));
            m.put("slug", str(r[2]));
            m.put("planKey", str(r[4]));
            m.put("startedAt", ts(r[3]));
            m.put("daysLeft", num(r[7]));
            out.add(m);
        }
        return out;
    }

    // ── Usage & health ──────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Map<String, Object> usage() {
        Map<String, Object> m = new LinkedHashMap<>();

        String dbStatus;
        try {
            em.createNativeQuery("SELECT 1").getSingleResult();
            dbStatus = "UP";
        } catch (Exception e) {
            dbStatus = "DOWN";
        }
        m.put("database", Map.of("status", dbStatus));

        m.put("faceService", faceServiceHealth());
        m.put("queue", rabbitHealth());
        m.put("storage", storageHealth());
        m.put("errors24h", errorCounts());
        return m;
    }

    private Map<String, Object> faceServiceHealth() {
        Map<String, Object> m = new LinkedHashMap<>();
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder()
                    .uri(URI.create(faceServiceUrl + "/health"))
                    .timeout(Duration.ofSeconds(3))
                    .GET();
            if (faceServiceKey != null && !faceServiceKey.isBlank()) {
                b.header("X-Face-Service-Key", faceServiceKey.trim());
            }
            HttpResponse<String> res = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
            m.put("status", res.statusCode() >= 200 && res.statusCode() < 300 ? "UP" : "DEGRADED");
            m.put("httpStatus", res.statusCode());
        } catch (Exception e) {
            m.put("status", "DOWN");
            m.put("detail", e.getClass().getSimpleName());
        }
        return m;
    }

    private Map<String, Object> rabbitHealth() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("host", rabbitHost);
        m.put("port", rabbitPort);
        try (java.net.Socket socket = new java.net.Socket()) {
            socket.connect(new java.net.InetSocketAddress(rabbitHost, rabbitPort), 2000);
            m.put("status", "UP");
        } catch (Exception e) {
            m.put("status", "DOWN");
        }
        return m;
    }

    private Map<String, Object> storageHealth() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("backend", captureBackend);
        if ("minio".equalsIgnoreCase(captureBackend)) {
            try {
                java.net.URI endpoint = java.net.URI.create(
                        System.getenv().getOrDefault("MINIO_ENDPOINT", "http://localhost:9000"));
                java.net.http.HttpResponse<Void> res = http.send(
                        HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(3))
                                .method("HEAD", HttpRequest.BodyPublishers.noBody()).build(),
                        HttpResponse.BodyHandlers.discarding());
                m.put("status", res.statusCode() < 500 ? "UP" : "DEGRADED");
            } catch (Exception e) {
                m.put("status", "DOWN");
            }
        } else {
            java.nio.file.Path p = java.nio.file.Path.of(captureStoragePath);
            m.put("status", java.nio.file.Files.isDirectory(p) ? "UP" : "MISSING");
            m.put("path", captureStoragePath);
        }
        return m;
    }

    private Map<String, Object> errorCounts() {
        Map<String, Object> m = new LinkedHashMap<>();
        try {
            m.put("failedLogins24h", scalarLong("""
                    SELECT count(*) FROM auth_events
                    WHERE type = 'LOGIN_FAIL' AND created_at > now() - interval '24 hours'
                    """));
            m.put("auditErrors24h", scalarLong("""
                    SELECT count(*) FROM audit_log
                    WHERE ts > now() - interval '24 hours'
                      AND (action ILIKE '%FAIL%' OR action ILIKE '%ERROR%')
                    """));
        } catch (Exception e) {
            m.put("failedLogins24h", -1);
            m.put("auditErrors24h", -1);
        }
        return m;
    }

    // ── Audit log ───────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Map<String, Object> auditLog(String action, int page, int size) {
        StringBuilder where = new StringBuilder("""
                WHERE (u.role = 'PLATFORM_OWNER'
                   OR a.action ILIKE ANY(ARRAY['%LOGIN%','%LOGOUT%','%2FA%','%PASSWORD%','%PLAN%','%PAYMENT%','%INVOICE%','%TENANT%','%ROLE%','%DELETE%','%EXPORT%']))
                """);
        List<Object> params = new ArrayList<>();
        if (action != null && !action.isBlank()) {
            where.append(" AND a.action ILIKE ?");
            params.add("%" + action.trim() + "%");
        }
        long total = scalarLong("""
                SELECT count(*) FROM audit_log a
                LEFT JOIN users u ON u.id = a.actor_user_id
                """ + where, params.toArray());
        String sql = """
                SELECT a.id, a.actor_user_id, u.username, u.role, a.action, a.entity_type,
                       a.entity_id, a.ts, a.tenant_id
                FROM audit_log a
                LEFT JOIN users u ON u.id = a.actor_user_id
                """ + where + " ORDER BY a.ts DESC LIMIT ? OFFSET ?";
        List<Object> pp = new ArrayList<>(params);
        pp.add(size);
        pp.add(page * size);
        Query query = em.createNativeQuery(sql);
        for (int i = 0; i < pp.size(); i++) query.setParameter(i + 1, pp.get(i));
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        List<Map<String, Object>> items = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", num(r[0]));
            m.put("actorUserId", num(r[1]));
            m.put("actorUsername", str(r[2]));
            m.put("actorRole", str(r[3]));
            m.put("action", str(r[4]));
            m.put("entityType", str(r[5]));
            m.put("entityId", num(r[6]));
            m.put("ts", ts(r[7]));
            m.put("tenantId", num(r[8]));
            items.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items);
        out.put("total", total);
        out.put("page", page);
        out.put("size", size);
        return out;
    }

    // ── Support ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Map<String, Object> support() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("contactEmail", "harshit77.edu@gmail.com");
        Query q = em.createNativeQuery("""
                SELECT id, name, requested_role, status, created_at
                FROM join_requests ORDER BY created_at DESC LIMIT 100
                """);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = q.getResultList();
        List<Map<String, Object>> items = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", num(r[0]));
            item.put("name", str(r[1]));
            item.put("requestedRole", str(r[2]));
            item.put("status", str(r[3]));
            item.put("createdAt", ts(r[4]));
            items.add(item);
        }
        m.put("joinRequests", items);
        return m;
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private long scalarLong(String sql, Object... params) {
        Query q = em.createNativeQuery(sql);
        for (int i = 0; i < params.length; i++) q.setParameter(i + 1, params[i]);
        Object v = q.getResultStream().findFirst().orElse(null);
        return v == null ? 0 : ((Number) v).longValue();
    }

    private Map<String, Object> institutionRow(Object[] r) {
        // columns: id,name,slug,status,type,city,state,created_at,effective_plan,
        //          sub_status,period_end,derived_status,student_count,faculty_count
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", num(r[0]));
        m.put("name", str(r[1]));
        m.put("slug", str(r[2]));
        m.put("tenantStatus", str(r[3]));
        m.put("institutionType", str(r[4]));
        m.put("city", str(r[5]));
        m.put("state", str(r[6]));
        m.put("createdAt", ts(r[7]));
        m.put("planKey", str(r[8]));
        m.put("subscriptionStatus", str(r[9]));
        m.put("periodEnd", ts(r[10]));
        m.put("status", str(r[11]));
        m.put("studentCount", num(r[12]));
        m.put("facultyCount", num(r[13]));
        return m;
    }

    private String derivedStatusFor(long tenantId) {
        Query q = em.createNativeQuery("""
                SELECT (%s) FROM tenants t
                LEFT JOIN subscriptions s ON s.tenant_id = t.id AND s.deleted_at IS NULL
                WHERE t.id = ?
                """.formatted(DERIVED_STATUS));
        q.setParameter(1, tenantId);
        Object v = q.getResultStream().findFirst().orElse(null);
        return v == null ? null : v.toString();
    }

    private Long bandForStudentCount(Long students) {
        if (students == null) return null;
        int[] bands = {100, 300, 600, 1000, 2000, 3000, 5000, 10000, 20000, 50000};
        for (int b : bands) {
            if (students <= b) return (long) b;
        }
        return 50000L;
    }

    private Integer pilotDaysLeft(long tenantId) {
        Query q = em.createNativeQuery("""
                SELECT GREATEST(0, EXTRACT(EPOCH FROM (
                    COALESCE(s.period_end,
                        COALESCE(s.created_at, t.created_at) + interval '14 days') - now()
                )) / 86400)::int
                FROM tenants t
                LEFT JOIN subscriptions s ON s.tenant_id = t.id AND s.deleted_at IS NULL
                WHERE t.id = ? AND t.deleted_at IS NULL AND (%s) = 'PILOT'
                """.formatted(DERIVED_STATUS));
        q.setParameter(1, tenantId);
        Object v = q.getResultStream().findFirst().orElse(null);
        return v == null ? null : ((Number) v).intValue();
    }

    private LocalDateTime lastActivity(long tenantId) {
        Object v = scalarObject("""
                SELECT GREATEST(
                    (SELECT max(created_at) FROM attendance_sessions WHERE tenant_id = ? AND deleted_at IS NULL),
                    (SELECT max(updated_at) FROM users WHERE tenant_id = ? AND deleted_at IS NULL),
                    (SELECT updated_at FROM tenants WHERE id = ? AND deleted_at IS NULL))
                """, tenantId, tenantId, tenantId);
        return v instanceof Timestamp ts ? ts.toLocalDateTime() : null;
    }

    private Object scalarObject(String sql, Object... params) {
        Query q = em.createNativeQuery(sql);
        for (int i = 0; i < params.length; i++) q.setParameter(i + 1, params[i]);
        return q.getSingleResult();
    }

    private List<Map<String, Object>> paymentsForTenant(long tenantId) {
        Query q = em.createNativeQuery("""
                SELECT id, plan_key, months, student_count, amount_inr, currency,
                       status, paid_at, created_at, razorpay_order_id IS NOT NULL
                FROM payments WHERE tenant_id = ? AND deleted_at IS NULL ORDER BY created_at DESC LIMIT 50
                """);
        q.setParameter(1, tenantId);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = q.getResultList();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", num(r[0]));
            m.put("planKey", str(r[1]));
            m.put("months", num(r[2]));
            m.put("studentCount", num(r[3]));
            m.put("amountInr", r[4]);
            m.put("currency", str(r[5]));
            m.put("status", str(r[6]));
            m.put("paidAt", ts(r[7]));
            m.put("createdAt", ts(r[8]));
            m.put("mode", Boolean.TRUE.equals(r[9]) ? "test" : "manual");
            out.add(m);
        }
        return out;
    }

    private static Long num(Object v) {
        if (v == null) return null;
        if (v instanceof Number n) return n.longValue();
        return Long.parseLong(v.toString());
    }

    private static String str(Object v) {
        return v == null ? null : v.toString();
    }

    private static String ts(Object v) {
        if (v == null) return null;
        if (v instanceof Timestamp t) return t.toLocalDateTime().toString();
        return v.toString();
    }
}
