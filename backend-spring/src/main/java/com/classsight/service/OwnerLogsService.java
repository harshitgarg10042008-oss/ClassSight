package com.classsight.service;

import com.classsight.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * FIX 6 Phase 4 — Owner log viewer, filtered CSV export, safeguarded log purge,
 * and optional per-type retention settings (default: keep forever).
 */
@Service
public class OwnerLogsService {

    public enum LogType {
        AUDIT_LOG,
        LOGIN_HISTORY,
        USAGE_ERRORS,
        EMAIL_OUTBOX,
        WEBHOOK_LOGS
    }

    public static final String PERMANENT_PURGE_ACTION = "OWNER_LOGS_PURGED";

    @PersistenceContext
    private EntityManager em;

    private final OwnerTrashService trashService;
    private final AuditLogService auditLogService;

    public OwnerLogsService(OwnerTrashService trashService, AuditLogService auditLogService) {
        this.trashService = trashService;
        this.auditLogService = auditLogService;
    }

    public static LogType parseType(String raw) {
        if (raw == null || raw.isBlank()) return LogType.AUDIT_LOG;
        try {
            return LogType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown log type: " + raw);
        }
    }

    // ── Filtered listing ────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Map<String, Object> list(String typeRaw, LocalDate from, LocalDate to,
                                    String actor, String action, Long tenantId,
                                    int page, int size) {
        LogType type = parseType(typeRaw);
        SqlFilter filter = buildFilter(type, from, to, actor, action, tenantId, null, false);

        long total;
        List<Map<String, Object>> items = new ArrayList<>();
        if (type == LogType.USAGE_ERRORS) {
            SqlFilter fAuth = buildUsageAuthFilter(from, to, actor, action, tenantId, null);
            SqlFilter fAudit = buildUsageAuditFilter(from, to, actor, action, tenantId, null, false);
            total = scalarLong("SELECT count(*) FROM auth_events ae LEFT JOIN users u ON u.id = ae.user_id " + fAuth.where, fAuth.params.toArray())
                    + scalarLong("SELECT count(*) FROM audit_log a LEFT JOIN users u ON u.id = a.actor_user_id " + fAudit.where, fAudit.params.toArray());
            String unionSql = """
                    SELECT source, id, actor_id, actor_name, action_name, entity_type, entity_id, tenant_id, ts
                    FROM (
                        SELECT 'AUTH_EVENT' AS source, ae.id, ae.user_id AS actor_id,
                               COALESCE(u.username, ae.username_attempted) AS actor_name,
                               ae.type AS action_name, 'AuthEvent' AS entity_type, ae.id AS entity_id,
                               ae.tenant_id, ae.created_at AS ts
                        FROM auth_events ae LEFT JOIN users u ON u.id = ae.user_id
                        %s
                        UNION ALL
                        SELECT 'AUDIT_LOG' AS source, a.id, a.actor_user_id AS actor_id,
                               u.username AS actor_name,
                               a.action AS action_name, a.entity_type, a.entity_id,
                               a.tenant_id, a.ts
                        FROM audit_log a LEFT JOIN users u ON u.id = a.actor_user_id
                        %s
                    ) combined
                    ORDER BY ts DESC LIMIT ? OFFSET ?
                    """.formatted(fAuth.where, fAudit.where);
            List<Object> pp = new ArrayList<>(fAuth.params);
            pp.addAll(fAudit.params);
            pp.add(size);
            pp.add(page * size);
            items = mapRows(nativeQuery(unionSql, pp));
        } else {
            total = scalarLong("SELECT count(*) " + filter.fromJoin + " " + filter.where, filter.params.toArray());
            String sql = filter.selectCols + " " + filter.fromJoin + " " + filter.where
                    + " ORDER BY " + filter.tsCol + " DESC LIMIT ? OFFSET ?";
            List<Object> pp = new ArrayList<>(filter.params);
            pp.add(size);
            pp.add(page * size);
            items = mapRows(nativeQuery(sql, pp));
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("type", type.name());
        out.put("items", items);
        out.put("total", total);
        out.put("page", page);
        out.put("size", size);
        return out;
    }

    @Transactional(readOnly = true)
    public String exportCsv(String typeRaw, LocalDate from, LocalDate to,
                            String actor, String action, Long tenantId,
                            String cutoffMode, LocalDate cutoffDate) {
        LogType type = parseType(typeRaw);
        Cutoff cutoff = cutoffMode != null && !cutoffMode.isBlank()
                ? resolveCutoff(cutoffMode, cutoffDate)
                : null;
        LocalDateTime cutoffTs = cutoff == null ? null : cutoff.before;

        List<Map<String, Object>> rows;
        if (type == LogType.USAGE_ERRORS) {
            SqlFilter fAuth = buildUsageAuthFilter(from, to, actor, action, tenantId, cutoffTs);
            SqlFilter fAudit = buildUsageAuditFilter(from, to, actor, action, tenantId, cutoffTs, cutoff != null);
            String sql = """
                    SELECT source, id, actor_id, actor_name, action_name, entity_type, entity_id, tenant_id, ts
                    FROM (
                        SELECT 'AUTH_EVENT' AS source, ae.id, ae.user_id AS actor_id,
                               COALESCE(u.username, ae.username_attempted) AS actor_name,
                               ae.type AS action_name, 'AuthEvent' AS entity_type, ae.id AS entity_id,
                               ae.tenant_id, ae.created_at AS ts
                        FROM auth_events ae LEFT JOIN users u ON u.id = ae.user_id
                        %s
                        UNION ALL
                        SELECT 'AUDIT_LOG' AS source, a.id, a.actor_user_id AS actor_id,
                               u.username AS actor_name,
                               a.action AS action_name, a.entity_type, a.entity_id,
                               a.tenant_id, a.ts
                        FROM audit_log a LEFT JOIN users u ON u.id = a.actor_user_id
                        %s
                    ) combined
                    ORDER BY ts DESC LIMIT 10000
                    """.formatted(fAuth.where, fAudit.where);
            List<Object> pp = new ArrayList<>(fAuth.params);
            pp.addAll(fAudit.params);
            rows = mapRows(nativeQuery(sql, pp));
        } else {
            SqlFilter f = buildFilter(type, from, to, actor, action, tenantId, cutoffTs, cutoff != null);
            String sql = f.selectCols + " " + f.fromJoin + " " + f.where
                    + " ORDER BY " + f.tsCol + " DESC LIMIT 10000";
            rows = mapRows(nativeQuery(sql, f.params));
        }

        StringBuilder sb = new StringBuilder("type,id,ts,actor,action,entity_type,entity_id,tenant_id,detail\n");
        for (Map<String, Object> r : rows) {
            sb.append(csv(r.get("type"))).append(',')
                    .append(csv(r.get("id"))).append(',')
                    .append(csv(r.get("ts"))).append(',')
                    .append(csv(r.get("actor"))).append(',')
                    .append(csv(r.get("action"))).append(',')
                    .append(csv(r.get("entityType"))).append(',')
                    .append(csv(r.get("entityId"))).append(',')
                    .append(csv(r.get("tenantId"))).append(',')
                    .append(csv(r.get("detail"))).append('\n');
        }
        return sb.toString();
    }

    // ── Preview & Clear Logs ────────────────────────────────────────────────

    private record Cutoff(String mode, LocalDateTime before, String label) {}

    private Cutoff resolveCutoff(String cutoffMode, LocalDate customDate) {
        String m = cutoffMode == null ? "30d" : cutoffMode.trim().toLowerCase();
        LocalDateTime now = LocalDateTime.now();
        return switch (m) {
            case "30d", "30" -> new Cutoff("30d", now.minusDays(30), "older than 30 days");
            case "90d", "90" -> new Cutoff("90d", now.minusDays(90), "older than 90 days");
            case "180d", "180" -> new Cutoff("180d", now.minusDays(180), "older than 180 days");
            case "custom" -> {
                if (customDate == null) throw new IllegalArgumentException("Custom cutoff date is required");
                yield new Cutoff("custom", customDate.plusDays(1).atStartOfDay(), "before " + customDate);
            }
            case "all" -> new Cutoff("all", null, "all");
            default -> throw new IllegalArgumentException("Unsupported cutoff: " + cutoffMode);
        };
    }

    @Transactional(readOnly = true)
    public Map<String, Object> previewClear(String typeRaw, String cutoffMode, LocalDate customDate) {
        LogType type = parseType(typeRaw);
        Cutoff cutoff = resolveCutoff(cutoffMode, customDate);
        long count = countForPurge(type, cutoff.before);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("logType", type.name());
        out.put("cutoffMode", cutoff.mode);
        out.put("cutoffLabel", cutoff.label);
        out.put("cutoffBefore", cutoff.before != null ? cutoff.before.toString() : null);
        out.put("count", count);
        out.put("requiresClearAllPhrase", "all".equals(cutoff.mode));
        out.put("permanentAuditNotice",
                "Clearing logs writes one permanent OWNER_LOGS_PURGED audit row that can never be deleted from the UI.");
        return out;
    }

    @Transactional
    public Map<String, Object> clearLogs(User owner, String typeRaw, String cutoffMode, LocalDate customDate,
                                         String confirmText, String password, String code,
                                         String ip, String userAgent) {
        if (!trashService.reauth(owner, password, code, ip, userAgent)) {
            auditLogService.record(null, owner.getId(), "OWNER_LOGS_CLEAR_REAUTH_FAIL",
                    "LogPurge", null, Map.of("logType", String.valueOf(typeRaw)), ip);
            throw new SecurityException("Re-authentication failed");
        }
        LogType type = parseType(typeRaw);
        Cutoff cutoff = resolveCutoff(cutoffMode, customDate);
        if ("all".equals(cutoff.mode)) {
            if (confirmText == null || !"CLEAR ALL".equals(confirmText.trim())) {
                throw new IllegalArgumentException("Type CLEAR ALL to confirm clearing all logs");
            }
        }

        int deleted = executePurge(type, cutoff.before);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("logType", type.name());
        details.put("cutoff", cutoff.label);
        details.put("count", deleted);
        details.put("byWhom", owner.getUsername());
        details.put("when", Instant.now().toString());
        auditLogService.record(null, owner.getId(), PERMANENT_PURGE_ACTION,
                "LogPurge", null, details, ip);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("logType", type.name());
        out.put("cutoff", cutoff.label);
        out.put("deletedCount", deleted);
        out.put("permanentAuditWritten", true);
        return out;
    }

    private long countForPurge(LogType type, LocalDateTime before) {
        return switch (type) {
            case AUDIT_LOG -> before == null
                    ? scalarLong("SELECT count(*) FROM audit_log WHERE action <> ?", PERMANENT_PURGE_ACTION)
                    : scalarLong("SELECT count(*) FROM audit_log WHERE action <> ? AND ts < ?", PERMANENT_PURGE_ACTION, Timestamp.valueOf(before));
            case LOGIN_HISTORY -> before == null
                    ? scalarLong("SELECT count(*) FROM auth_events")
                    : scalarLong("SELECT count(*) FROM auth_events WHERE created_at < ?", Timestamp.valueOf(before));
            case USAGE_ERRORS -> {
                long ae = before == null
                        ? scalarLong("SELECT count(*) FROM auth_events WHERE type = 'LOGIN_FAIL'")
                        : scalarLong("SELECT count(*) FROM auth_events WHERE type = 'LOGIN_FAIL' AND created_at < ?", Timestamp.valueOf(before));
                long al = before == null
                        ? scalarLong("SELECT count(*) FROM audit_log WHERE action <> ? AND (action ILIKE '%FAIL%' OR action ILIKE '%ERROR%')", PERMANENT_PURGE_ACTION)
                        : scalarLong("SELECT count(*) FROM audit_log WHERE action <> ? AND (action ILIKE '%FAIL%' OR action ILIKE '%ERROR%') AND ts < ?", PERMANENT_PURGE_ACTION, Timestamp.valueOf(before));
                yield ae + al;
            }
            case EMAIL_OUTBOX -> before == null
                    ? scalarLong("SELECT count(*) FROM email_outbox")
                    : scalarLong("SELECT count(*) FROM email_outbox WHERE created_at < ?", Timestamp.valueOf(before));
            case WEBHOOK_LOGS -> before == null
                    ? scalarLong("SELECT count(*) FROM webhook_deliveries")
                    : scalarLong("SELECT count(*) FROM webhook_deliveries WHERE created_at < ?", Timestamp.valueOf(before));
        };
    }

    private int executePurge(LogType type, LocalDateTime before) {
        em.createNativeQuery("SET LOCAL classsight.allow_audit_purge = 'on'").executeUpdate();
        return switch (type) {
            case AUDIT_LOG -> before == null
                    ? exec("DELETE FROM audit_log WHERE action <> ?", PERMANENT_PURGE_ACTION)
                    : exec("DELETE FROM audit_log WHERE action <> ? AND ts < ?", PERMANENT_PURGE_ACTION, Timestamp.valueOf(before));
            case LOGIN_HISTORY -> before == null
                    ? exec("DELETE FROM auth_events")
                    : exec("DELETE FROM auth_events WHERE created_at < ?", Timestamp.valueOf(before));
            case USAGE_ERRORS -> {
                int ae = before == null
                        ? exec("DELETE FROM auth_events WHERE type = 'LOGIN_FAIL'")
                        : exec("DELETE FROM auth_events WHERE type = 'LOGIN_FAIL' AND created_at < ?", Timestamp.valueOf(before));
                int al = before == null
                        ? exec("DELETE FROM audit_log WHERE action <> ? AND (action ILIKE '%FAIL%' OR action ILIKE '%ERROR%')", PERMANENT_PURGE_ACTION)
                        : exec("DELETE FROM audit_log WHERE action <> ? AND (action ILIKE '%FAIL%' OR action ILIKE '%ERROR%') AND ts < ?", PERMANENT_PURGE_ACTION, Timestamp.valueOf(before));
                yield ae + al;
            }
            case EMAIL_OUTBOX -> before == null
                    ? exec("DELETE FROM email_outbox")
                    : exec("DELETE FROM email_outbox WHERE created_at < ?", Timestamp.valueOf(before));
            case WEBHOOK_LOGS -> before == null
                    ? exec("DELETE FROM webhook_deliveries")
                    : exec("DELETE FROM webhook_deliveries WHERE created_at < ?", Timestamp.valueOf(before));
        };
    }

    // ── Optional automatic retention settings & sweep ───────────────────────

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listRetention() {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery(
                "SELECT log_type, retention_days, updated_at FROM owner_log_retention ORDER BY log_type")
                .getResultList();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("logType", r[0] == null ? null : r[0].toString());
            m.put("retentionDays", r[1] == null ? null : ((Number) r[1]).intValue());
            m.put("updatedAt", r[2] == null ? null : r[2].toString());
            out.add(m);
        }
        return out;
    }

    @Transactional
    public Map<String, Object> updateRetention(User owner, String typeRaw, Integer retentionDays, String ip) {
        LogType type = parseType(typeRaw);
        Integer cleanDays = (retentionDays == null || retentionDays <= 0) ? null : retentionDays;
        exec("""
                INSERT INTO owner_log_retention (log_type, retention_days, updated_at, updated_by)
                VALUES (?, ?, now(), ?)
                ON CONFLICT (log_type) DO UPDATE
                SET retention_days = EXCLUDED.retention_days,
                    updated_at = now(),
                    updated_by = EXCLUDED.updated_by
                """, type.name(), cleanDays, owner.getId());
        auditLogService.record(null, owner.getId(), "OWNER_LOG_RETENTION_UPDATED",
                "LogRetention", null,
                Map.of("logType", type.name(),
                        "retentionDays", cleanDays == null ? "KEEP_FOREVER" : cleanDays),
                ip);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("logType", type.name());
        out.put("retentionDays", cleanDays);
        return out;
    }

    /** Scheduled & manual sweep: deletes rows older than retention_days when configured (> 0). */
    @Transactional
    public Map<String, Integer> runRetentionSweep() {
        Map<String, Integer> deletedByType = new LinkedHashMap<>();
        for (Map<String, Object> cfg : listRetention()) {
            Integer days = (Integer) cfg.get("retentionDays");
            if (days == null || days <= 0) continue;
            LogType type = parseType(String.valueOf(cfg.get("logType")));
            LocalDateTime cutoff = LocalDateTime.now().minusDays(days);
            int deleted = executePurge(type, cutoff);
            deletedByType.put(type.name(), deleted);
            if (deleted > 0) {
                auditLogService.record(null, null, PERMANENT_PURGE_ACTION,
                        "LogPurge", null,
                        Map.of("logType", type.name(),
                                "cutoff", "retention > " + days + " days",
                                "count", deleted,
                                "byWhom", "retention-job",
                                "when", Instant.now().toString()),
                        null);
            }
        }
        return deletedByType;
    }

    // ── SQL Filter builders ─────────────────────────────────────────────────

    private static class SqlFilter {
        String selectCols;
        String fromJoin;
        String where;
        String tsCol;
        List<Object> params = new ArrayList<>();
    }

    private SqlFilter buildFilter(LogType type, LocalDate from, LocalDate to,
                                  String actor, String action, Long tenantId,
                                  LocalDateTime cutoffBefore, boolean excludePermanentPurge) {
        SqlFilter f = new SqlFilter();
        StringBuilder w = new StringBuilder("WHERE 1=1");
        switch (type) {
            case AUDIT_LOG -> {
                f.selectCols = "SELECT 'AUDIT_LOG' AS source, a.id, a.actor_user_id AS actor_id, u.username AS actor_name, a.action AS action_name, a.entity_type, a.entity_id, a.tenant_id, a.ts";
                f.fromJoin = "FROM audit_log a LEFT JOIN users u ON u.id = a.actor_user_id";
                f.tsCol = "a.ts";
                if (excludePermanentPurge) {
                    w.append(" AND a.action <> ?");
                    f.params.add(PERMANENT_PURGE_ACTION);
                }
                if (actor != null && !actor.isBlank()) {
                    w.append(" AND u.username ILIKE ?");
                    f.params.add("%" + actor.trim() + "%");
                }
                if (action != null && !action.isBlank()) {
                    w.append(" AND a.action ILIKE ?");
                    f.params.add("%" + action.trim() + "%");
                }
                if (tenantId != null) {
                    w.append(" AND a.tenant_id = ?");
                    f.params.add(tenantId);
                }
            }
            case LOGIN_HISTORY -> {
                f.selectCols = "SELECT 'LOGIN_HISTORY' AS source, ae.id, ae.user_id AS actor_id, COALESCE(u.username, ae.username_attempted) AS actor_name, ae.type AS action_name, 'AuthEvent' AS entity_type, ae.id AS entity_id, ae.tenant_id, ae.created_at AS ts";
                f.fromJoin = "FROM auth_events ae LEFT JOIN users u ON u.id = ae.user_id";
                f.tsCol = "ae.created_at";
                if (actor != null && !actor.isBlank()) {
                    String like = "%" + actor.trim() + "%";
                    w.append(" AND (u.username ILIKE ? OR ae.username_attempted ILIKE ?)");
                    f.params.add(like); f.params.add(like);
                }
                if (action != null && !action.isBlank()) {
                    w.append(" AND ae.type ILIKE ?");
                    f.params.add("%" + action.trim() + "%");
                }
                if (tenantId != null) {
                    w.append(" AND ae.tenant_id = ?");
                    f.params.add(tenantId);
                }
            }
            case EMAIL_OUTBOX -> {
                f.selectCols = "SELECT 'EMAIL_OUTBOX' AS source, eo.id, NULL::bigint AS actor_id, eo.to_address AS actor_name, eo.template || ' (' || eo.status || ')' AS action_name, eo.channel AS entity_type, eo.id AS entity_id, eo.tenant_id, eo.created_at AS ts";
                f.fromJoin = "FROM email_outbox eo";
                f.tsCol = "eo.created_at";
                if (actor != null && !actor.isBlank()) {
                    w.append(" AND eo.to_address ILIKE ?");
                    f.params.add("%" + actor.trim() + "%");
                }
                if (action != null && !action.isBlank()) {
                    String like = "%" + action.trim() + "%";
                    w.append(" AND (eo.template ILIKE ? OR eo.status ILIKE ?)");
                    f.params.add(like); f.params.add(like);
                }
                if (tenantId != null) {
                    w.append(" AND eo.tenant_id = ?");
                    f.params.add(tenantId);
                }
            }
            case WEBHOOK_LOGS -> {
                f.selectCols = "SELECT 'WEBHOOK_LOGS' AS source, wd.id, NULL::bigint AS actor_id, we.name AS actor_name, wd.event_name || ' (' || wd.status || ')' AS action_name, 'Webhook' AS entity_type, wd.endpoint_id AS entity_id, we.tenant_id, wd.created_at AS ts";
                f.fromJoin = "FROM webhook_deliveries wd JOIN webhook_endpoints we ON we.id = wd.endpoint_id";
                f.tsCol = "wd.created_at";
                if (actor != null && !actor.isBlank()) {
                    w.append(" AND we.name ILIKE ?");
                    f.params.add("%" + actor.trim() + "%");
                }
                if (action != null && !action.isBlank()) {
                    String like = "%" + action.trim() + "%";
                    w.append(" AND (wd.event_name ILIKE ? OR wd.status ILIKE ?)");
                    f.params.add(like); f.params.add(like);
                }
                if (tenantId != null) {
                    w.append(" AND we.tenant_id = ?");
                    f.params.add(tenantId);
                }
            }
            default -> {
                f.tsCol = "ts";
            }
        }
        if (from != null) {
            w.append(" AND ").append(f.tsCol).append(" >= ?");
            f.params.add(Timestamp.valueOf(from.atStartOfDay()));
        }
        if (to != null) {
            w.append(" AND ").append(f.tsCol).append(" < ?");
            f.params.add(Timestamp.valueOf(to.plusDays(1).atStartOfDay()));
        }
        if (cutoffBefore != null) {
            w.append(" AND ").append(f.tsCol).append(" < ?");
            f.params.add(Timestamp.valueOf(cutoffBefore));
        }
        f.where = w.toString();
        return f;
    }

    private SqlFilter buildUsageAuthFilter(LocalDate from, LocalDate to, String actor,
                                           String action, Long tenantId, LocalDateTime cutoffBefore) {
        SqlFilter f = new SqlFilter();
        StringBuilder w = new StringBuilder("WHERE ae.type = 'LOGIN_FAIL'");
        if (actor != null && !actor.isBlank()) {
            String like = "%" + actor.trim() + "%";
            w.append(" AND (u.username ILIKE ? OR ae.username_attempted ILIKE ?)");
            f.params.add(like); f.params.add(like);
        }
        if (action != null && !action.isBlank()) {
            w.append(" AND ae.type ILIKE ?");
            f.params.add("%" + action.trim() + "%");
        }
        if (tenantId != null) { w.append(" AND ae.tenant_id = ?"); f.params.add(tenantId); }
        if (from != null) { w.append(" AND ae.created_at >= ?"); f.params.add(Timestamp.valueOf(from.atStartOfDay())); }
        if (to != null) { w.append(" AND ae.created_at < ?"); f.params.add(Timestamp.valueOf(to.plusDays(1).atStartOfDay())); }
        if (cutoffBefore != null) { w.append(" AND ae.created_at < ?"); f.params.add(Timestamp.valueOf(cutoffBefore)); }
        f.where = w.toString();
        return f;
    }

    private SqlFilter buildUsageAuditFilter(LocalDate from, LocalDate to, String actor,
                                            String action, Long tenantId, LocalDateTime cutoffBefore,
                                            boolean excludePermanentPurge) {
        SqlFilter f = new SqlFilter();
        StringBuilder w = new StringBuilder("WHERE (a.action ILIKE '%FAIL%' OR a.action ILIKE '%ERROR%')");
        if (excludePermanentPurge) {
            w.append(" AND a.action <> ?");
            f.params.add(PERMANENT_PURGE_ACTION);
        }
        if (actor != null && !actor.isBlank()) {
            w.append(" AND u.username ILIKE ?");
            f.params.add("%" + actor.trim() + "%");
        }
        if (action != null && !action.isBlank()) {
            w.append(" AND a.action ILIKE ?");
            f.params.add("%" + action.trim() + "%");
        }
        if (tenantId != null) { w.append(" AND a.tenant_id = ?"); f.params.add(tenantId); }
        if (from != null) { w.append(" AND a.ts >= ?"); f.params.add(Timestamp.valueOf(from.atStartOfDay())); }
        if (to != null) { w.append(" AND a.ts < ?"); f.params.add(Timestamp.valueOf(to.plusDays(1).atStartOfDay())); }
        if (cutoffBefore != null) { w.append(" AND a.ts < ?"); f.params.add(Timestamp.valueOf(cutoffBefore)); }
        f.where = w.toString();
        return f;
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private List<Object[]> nativeQuery(String sql, List<Object> params) {
        Query q = em.createNativeQuery(sql);
        for (int i = 0; i < params.size(); i++) q.setParameter(i + 1, params.get(i));
        return q.getResultList();
    }

    private List<Map<String, Object>> mapRows(List<Object[]> rows) {
        List<Map<String, Object>> out = new ArrayList<>(rows.size());
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", r[0] == null ? null : r[0].toString());
            m.put("id", r[1] == null ? null : ((Number) r[1]).longValue());
            m.put("actorId", r[2] == null ? null : ((Number) r[2]).longValue());
            m.put("actor", r[3] == null ? null : r[3].toString());
            m.put("action", r[4] == null ? null : r[4].toString());
            m.put("entityType", r[5] == null ? null : r[5].toString());
            m.put("entityId", r[6] == null ? null : ((Number) r[6]).longValue());
            m.put("tenantId", r[7] == null ? null : ((Number) r[7]).longValue());
            m.put("ts", r[8] instanceof Timestamp t ? t.toLocalDateTime().toString() : (r[8] == null ? null : r[8].toString()));
            m.put("permanent", PERMANENT_PURGE_ACTION.equals(m.get("action")));
            out.add(m);
        }
        return out;
    }

    private long scalarLong(String sql, Object... params) {
        Query q = em.createNativeQuery(sql);
        for (int i = 0; i < params.length; i++) q.setParameter(i + 1, params[i]);
        Object v = q.getSingleResult();
        return v == null ? 0 : ((Number) v).longValue();
    }

    private int exec(String sql, Object... params) {
        Query q = em.createNativeQuery(sql);
        for (int i = 0; i < params.length; i++) q.setParameter(i + 1, params[i]);
        return q.executeUpdate();
    }

    private static String csv(Object v) {
        if (v == null) return "";
        String s = v.toString();
        return s.contains(",") || s.contains("\"") || s.contains("\n")
                ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }
}
