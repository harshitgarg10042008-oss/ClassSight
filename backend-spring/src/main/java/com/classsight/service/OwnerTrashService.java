package com.classsight.service;

import com.classsight.entity.TrashItem;
import com.classsight.entity.User;
import com.classsight.repository.TrashItemRepository;
import com.classsight.repository.UserRepository;
import com.classsight.security.PasswordUpgradeService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * FIX 6 Phase 2 — platform-owner delete powers.
 *
 * Every destructive action is: re-authenticated (owner password OR TOTP),
 * previewed with exact row counts, confirmed by typing the item's exact name
 * (or "DELETE N ITEMS" for bulk), soft-deleted for 7 days (hidden + locked,
 * undoable from the Trash page), then hard-purged by a scheduled job or an
 * explicit "Delete now". Hard purge deletes DB rows in FK-safe order inside
 * ONE transaction and removes MinIO photo objects. Audit entries store ids
 * and counts only — never personal data.
 */
@Service
public class OwnerTrashService {

    private static final Logger log = LoggerFactory.getLogger(OwnerTrashService.class);
    private static final long TRASH_DAYS = 7;
    private static final long DELETE_RATE_PER_HOUR = 30;

    @PersistenceContext
    private EntityManager em;

    private final TrashItemRepository trashItems;
    private final UserRepository users;
    private final PasswordUpgradeService passwords;
    private final TwoFactorService twoFactorService;
    private final AuditLogService auditLogService;
    private final ObjectProvider<StorageService> storageProvider;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private final ConcurrentHashMap<String, Bucket> deleteBuckets = new ConcurrentHashMap<>();

    public OwnerTrashService(TrashItemRepository trashItems,
                             UserRepository users,
                             PasswordUpgradeService passwords,
                             TwoFactorService twoFactorService,
                             AuditLogService auditLogService,
                             ObjectProvider<StorageService> storageProvider) {
        this.trashItems = trashItems;
        this.users = users;
        this.passwords = passwords;
        this.twoFactorService = twoFactorService;
        this.auditLogService = auditLogService;
        this.storageProvider = storageProvider;
    }

    // ── Re-auth & rate limit ────────────────────────────────────────────────

    /** Password OR TOTP re-authentication for destructive owner actions. */
    public boolean reauth(User owner, String password, String code, String ip, String userAgent) {
        boolean ok = false;
        if (password != null && !password.isBlank()
                && passwords.matches(password, owner.getPassword())) {
            ok = true;
        }
        if (!ok && code != null && !code.isBlank()) {
            ok = twoFactorService.verifyUserCode(owner, code, ip, userAgent);
        }
        return ok;
    }

    private void checkRateLimit(User owner) {
        Bucket bucket = deleteBuckets.computeIfAbsent("owner-trash:" + owner.getId(), k ->
                Bucket.builder()
                        .addLimit(Bandwidth.builder()
                                .capacity(DELETE_RATE_PER_HOUR)
                                .refillGreedy(DELETE_RATE_PER_HOUR,
                                        java.time.Duration.ofHours(1))
                                .build())
                        .build());
        if (deleteBuckets.size() > 10_000) deleteBuckets.clear();
        if (!bucket.tryConsume(1)) {
            throw new RateLimitedException("Too many delete operations. Try again later.");
        }
    }

    public static class RateLimitedException extends RuntimeException {
        public RateLimitedException(String msg) { super(msg); }
    }

    // ── Listing / preview ───────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Map<String, Object> list(String status) {
        String st = (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status.trim()))
                ? null : status.trim().toUpperCase();
        List<TrashItem> rows = st == null
                ? trashItems.findAll(org.springframework.data.domain.Sort.by(
                        org.springframework.data.domain.Sort.Direction.DESC, "deletedAt"))
                : trashItems.findByStatusOrderByDeletedAtDesc(st);
        List<Map<String, Object>> items = new ArrayList<>();
        for (TrashItem t : rows) {
            items.add(toMap(t));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items);
        return out;
    }

    private Map<String, Object> toMap(TrashItem t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", t.getId());
        m.put("entityType", t.getEntityType());
        m.put("entityId", t.getEntityId());
        m.put("groupKey", t.getGroupKey());
        m.put("displayName", t.getDisplayName());
        m.put("tenantId", t.getTenantId());
        m.put("counts", t.getCounts());
        m.put("deletedAt", t.getDeletedAt() != null ? t.getDeletedAt().toString() : null);
        m.put("purgeAfter", t.getPurgeAfter() != null ? t.getPurgeAfter().toString() : null);
        m.put("status", t.getStatus());
        return m;
    }

    /** Preview: exact display name + row counts for the typed confirmation. */
    @Transactional(readOnly = true)
    public Map<String, Object> preview(String entityType, Long entityId) {
        return preview(entityType, entityId, null);
    }

    /** Preview: single or bulk exact display name + aggregated row counts. */
    @Transactional(readOnly = true)
    public Map<String, Object> preview(String entityType, Long entityId, List<Long> entityIds) {
        List<Long> rawIds = (entityIds != null && !entityIds.isEmpty())
                ? entityIds : (entityId != null ? List.of(entityId) : List.of());
        if (rawIds.isEmpty() || rawIds.stream().anyMatch(java.util.Objects::isNull)) {
            throw new IllegalArgumentException("entityId is required");
        }
        List<Long> ids = rawIds.stream().distinct().toList();
        if (ids.size() == 1) {
            Resolved r = resolve(entityType, ids.get(0));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("entityType", r.type);
            out.put("entityId", r.entityId);
            out.put("displayName", r.displayName);
            out.put("confirmText", r.displayName);
            out.put("counts", publicCounts(r.counts));
            out.put("tenantId", r.tenantId);
            out.put("count", 1);
            return out;
        }
        Map<String, Object> totalCounts = new LinkedHashMap<>();
        List<String> names = new ArrayList<>();
        String resolvedType = null;
        for (Long id : ids) {
            Resolved r = resolve(entityType, id);
            resolvedType = r.type;
            names.add(r.displayName);
            for (Map.Entry<String, Object> e : publicCounts(r.counts).entrySet()) {
                if (e.getValue() instanceof Number n) {
                    totalCounts.merge(e.getKey(), n.longValue(), (a, b) -> ((Number) a).longValue() + ((Number) b).longValue());
                }
            }
        }
        totalCounts.put("selectedItems", (long) ids.size());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("entityType", resolvedType);
        out.put("entityIds", ids);
        out.put("displayName", ids.size() + " items");
        out.put("names", names);
        out.put("confirmText", "DELETE " + ids.size() + " ITEMS");
        out.put("counts", totalCounts);
        out.put("count", ids.size());
        return out;
    }

    private static Map<String, Object> publicCounts(Map<String, Object> raw) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (raw == null) return out;
        for (Map.Entry<String, Object> e : raw.entrySet()) {
            if (!e.getKey().startsWith("_")) out.put(e.getKey(), e.getValue());
        }
        return out;
    }

    // ── Soft delete ─────────────────────────────────────────────────────────

    @Transactional
    public Map<String, Object> softDelete(User owner, String entityType, Long entityId,
                                          List<Long> entityIds, String confirmName,
                                          String password, String code,
                                          String ip, String userAgent) {
        checkRateLimit(owner);
        if (!reauth(owner, password, code, ip, userAgent)) {
            auditLogService.record(null, owner.getId(), "OWNER_DELETE_REAUTH_FAIL",
                    "TrashItem", null, Map.of("entityType", String.valueOf(entityType)), ip);
            throw new SecurityException("Re-authentication failed");
        }

        List<Long> rawIds = (entityIds != null && !entityIds.isEmpty())
                ? entityIds : (entityId != null ? List.of(entityId) : List.of());
        if (rawIds.isEmpty() || rawIds.stream().anyMatch(java.util.Objects::isNull)) {
            throw new IllegalArgumentException("entityId is required");
        }
        List<Long> ids = rawIds.stream().distinct().toList();

        boolean bulk = ids.size() > 1;
        String expectedConfirm = bulk
                ? "DELETE " + ids.size() + " ITEMS"
                : null;

        List<Resolved> resolved = new ArrayList<>(ids.size());
        for (Long id : ids) {
            resolved.add(resolve(entityType, id));
        }

        String supplied = confirmName == null ? "" : confirmName.trim();
        for (Resolved r : resolved) {
            String required = bulk ? expectedConfirm : r.displayName;
            if (required == null || !required.equals(supplied)) {
                throw new IllegalArgumentException(bulk
                        ? "Type DELETE " + ids.size() + " ITEMS to confirm"
                        : "Typed name does not match. Type the exact name to confirm.");
            }
        }

        String groupKey = bulk ? UUID.randomUUID().toString() : null;
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime purgeAfter = now.plusDays(TRASH_DAYS);
        List<Map<String, Object>> created = new ArrayList<>();

        for (Resolved r : resolved) {
            applySoftDelete(r, now);
            TrashItem t = new TrashItem();
            t.setEntityType(r.type);
            t.setEntityId(r.entityId);
            t.setGroupKey(groupKey);
            t.setDisplayName(r.displayName);
            t.setTenantId(r.tenantId);
            t.setCounts(r.counts);
            t.setDeletedBy(owner.getId());
            t.setDeletedAt(now);
            t.setPurgeAfter(purgeAfter);
            t.setStatus("TRASHED");
            trashItems.save(t);
            created.add(toMap(t));
        }

        auditLogService.record(null, owner.getId(), "OWNER_ITEMS_TRASHED",
                "TrashItem", null,
                Map.of("entityType", String.valueOf(entityType).toUpperCase(),
                        "count", created.size(),
                        "entityIds", ids,
                        "groupKey", String.valueOf(groupKey)),
                ip);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("trashed", created.size());
        out.put("purgeAfter", purgeAfter.toString());
        out.put("items", created);
        return out;
    }

    // ── Undo ────────────────────────────────────────────────────────────────

    @Transactional
    public Map<String, Object> undo(User owner, long trashId, String ip) {
        TrashItem t = trashItems.findById(trashId)
                .orElseThrow(() -> new IllegalArgumentException("Trash item not found"));
        if (!"TRASHED".equals(t.getStatus())) {
            throw new IllegalStateException("Only trashed items can be restored");
        }
        restore(t);
        t.setStatus("RESTORED");
        trashItems.save(t);
        auditLogService.record(null, owner.getId(), "OWNER_ITEM_RESTORED",
                "TrashItem", t.getId(),
                Map.of("entityType", t.getEntityType(), "entityId", t.getEntityId()), ip);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "RESTORED");
        out.put("id", t.getId());
        return out;
    }

    /** Undo every still-trashed item of a bulk group at once. */
    @Transactional
    public Map<String, Object> undoGroup(User owner, String groupKey, String ip) {
        List<TrashItem> items = trashItems.findTrashedByGroup(groupKey);
        if (items.isEmpty()) throw new IllegalArgumentException("Trash group not found");
        int n = 0;
        for (TrashItem t : items) {
            restore(t);
            t.setStatus("RESTORED");
            trashItems.save(t);
            n++;
        }
        auditLogService.record(null, owner.getId(), "OWNER_ITEMS_RESTORED",
                "TrashItem", null,
                Map.of("groupKey", groupKey, "count", n), ip);
        return Map.of("status", "RESTORED", "count", n);
    }

    // ── Purge ───────────────────────────────────────────────────────────────

    @Transactional
    public Map<String, Object> purgeNow(User owner, long trashId,
                                        String password, String code, String ip, String userAgent) {
        checkRateLimit(owner);
        TrashItem t = trashItems.findById(trashId)
                .orElseThrow(() -> new IllegalArgumentException("Trash item not found"));
        if (!"TRASHED".equals(t.getStatus())) {
            throw new IllegalStateException("Only trashed items can be purged");
        }
        if (!reauth(owner, password, code, ip, userAgent)) {
            auditLogService.record(null, owner.getId(), "OWNER_PURGE_REAUTH_FAIL",
                    "TrashItem", t.getId(), Map.of("entityType", t.getEntityType()), ip);
            throw new SecurityException("Re-authentication failed");
        }
        return purgeItem(t, owner.getId(), ip);
    }

    /** Ids of trash items whose 7-day window has elapsed. */
    @Transactional(readOnly = true)
    public List<Long> duePurgeIds() {
        return trashItems.findDueForPurge(LocalDateTime.now()).stream()
                .map(TrashItem::getId).toList();
    }

    /** Purges one due item in its own transaction (REQUIRES_NEW via proxy). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void purgeOneDue(long trashId) {
        TrashItem fresh = trashItems.findById(trashId).orElse(null);
        if (fresh == null || !"TRASHED".equals(fresh.getStatus())) return;
        if (fresh.getPurgeAfter() != null && fresh.getPurgeAfter().isAfter(LocalDateTime.now())) return;
        purgeItem(fresh, fresh.getDeletedBy(), null);
    }

    /**
     * Hard purge in ONE transaction: DB rows in FK-safe order + MinIO objects.
     * Audit stores ids/counts only. Trash row is kept (status=PURGED) as the
     * permanent record; display_name is scrubbed of personal data.
     */
    private Map<String, Object> purgeItem(TrashItem t, Long actorId, String ip) {
        String type = t.getEntityType();
        Long entityId = t.getEntityId();
        Map<String, Object> rowCounts = new LinkedHashMap<>();
        int objectsRemoved = 0;

        switch (type) {
            case "INSTITUTION" -> {
                Long tenantId = entityId;
                List<String> keys = collectInstitutionObjectKeys(tenantId);
                objectsRemoved = deleteObjects(keys);
                purgeInstitution(tenantId, rowCounts);
            }
            case "USER" -> {
                purgeUser(entityId, rowCounts);
            }
            case "STUDENT" -> {
                List<String> keys = collectStudentObjectKeys(entityId);
                objectsRemoved = deleteObjects(keys);
                purgeStudent(entityId, rowCounts);
            }
            case "ATTENDANCE" -> {
                List<String> keys = collectAttendanceObjectKeys(entityId);
                objectsRemoved = deleteObjects(keys);
                purgeAttendance(entityId, rowCounts);
            }
            case "PILOT" -> purgePilot(entityId, rowCounts);
            case "PAYMENT" -> purgePayment(entityId, rowCounts);
            default -> throw new IllegalArgumentException("Unknown trash entity type: " + type);
        }

        t.setStatus("PURGED");
        t.setDisplayName(type + "#" + entityId); // scrub personal data
        trashItems.save(t);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("trashId", t.getId());
        summary.put("entityType", type);
        summary.put("entityId", entityId);
        if (t.getGroupKey() != null) summary.put("groupKey", t.getGroupKey());
        summary.put("rowsDeleted", rowCounts);
        summary.put("objectsRemoved", objectsRemoved);
        auditLogService.record(null, actorId, "OWNER_ITEM_PURGED",
                "TrashItem", t.getId(), summary, ip);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "PURGED");
        out.put("id", t.getId());
        out.put("rowsDeleted", rowCounts);
        out.put("objectsRemoved", objectsRemoved);
        return out;
    }

    // ── Resolve targets ─────────────────────────────────────────────────────

    private record Resolved(String type, Long entityId, Long tenantId,
                            String displayName, Map<String, Object> counts,
                            Map<String, Object> restoreState) {}

    private Resolved resolve(String entityType, Long entityId) {
        if (entityType == null || entityId == null) {
            throw new IllegalArgumentException("entityType and entityId are required");
        }
        return switch (entityType.trim().toUpperCase()) {
            case "INSTITUTION" -> resolveInstitution(entityId);
            case "USER" -> resolveUser(entityId);
            case "STUDENT" -> resolveStudent(entityId);
            case "ATTENDANCE" -> resolveAttendance(entityId);
            case "PILOT" -> resolvePilot(entityId);
            case "PAYMENT" -> resolvePayment(entityId);
            default -> throw new IllegalArgumentException("Unknown entityType: " + entityType);
        };
    }

    private Resolved resolveInstitution(long tenantId) {
        Object[] r = (Object[]) em.createNativeQuery("""
                SELECT name, deleted_at FROM tenants WHERE id = ?
                """).setParameter(1, tenantId).getResultStream().findFirst().orElse(null);
        if (r == null) throw new IllegalArgumentException("Institution not found");
        if (r[1] != null) throw new IllegalStateException("Institution is already in trash");
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("users", scalarLong("SELECT count(*) FROM users WHERE tenant_id = ? AND deleted_at IS NULL", tenantId));
        counts.put("students", scalarLong("SELECT count(*) FROM students WHERE tenant_id = ? AND deleted_at IS NULL", tenantId));
        counts.put("attendanceSessions", scalarLong("SELECT count(*) FROM attendance_sessions WHERE tenant_id = ? AND deleted_at IS NULL", tenantId));
        counts.put("attendanceRecords", scalarLong("SELECT count(*) FROM attendance_records WHERE tenant_id = ? AND deleted_at IS NULL", tenantId));
        counts.put("payments", scalarLong("SELECT count(*) FROM payments WHERE tenant_id = ? AND deleted_at IS NULL", tenantId));
        counts.put("subscriptions", scalarLong("SELECT count(*) FROM subscriptions WHERE tenant_id = ? AND deleted_at IS NULL", tenantId));
        return new Resolved("INSTITUTION", tenantId, tenantId, String.valueOf(r[0]), counts, Map.of());
    }

    private Resolved resolveUser(long userId) {
        Object[] r = (Object[]) em.createNativeQuery("""
                SELECT full_name, username, role, tenant_id, enabled, deleted_at
                FROM users WHERE id = ?
                """).setParameter(1, userId).getResultStream().findFirst().orElse(null);
        if (r == null) throw new IllegalArgumentException("User not found");
        if (r[5] != null) throw new IllegalStateException("User is already in trash");
        long ownerCount = scalarLong("SELECT count(*) FROM users WHERE role = 'PLATFORM_OWNER' AND deleted_at IS NULL");
        if ("PLATFORM_OWNER".equals(String.valueOf(r[2])) || ownerCount <= 1 && "PLATFORM_OWNER".equals(String.valueOf(r[2]))) {
            throw new IllegalArgumentException("The platform owner account cannot be deleted");
        }
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("role", String.valueOf(r[2]));
        counts.put("_enabled", Boolean.TRUE.equals(r[4]));
        counts.put("sessionsAsFaculty", scalarLong(
                "SELECT count(*) FROM attendance_sessions WHERE faculty_id = ? AND deleted_at IS NULL", userId));
        counts.put("refreshTokens", scalarLong(
                "SELECT count(*) FROM refresh_tokens WHERE user_id = ?", userId));
        return new Resolved("USER", userId, r[3] == null ? null : ((Number) r[3]).longValue(),
                String.valueOf(r[0]), counts, Map.of());
    }

    private Resolved resolveStudent(long studentId) {
        Object[] r = (Object[]) em.createNativeQuery("""
                SELECT first_name, last_name, tenant_id, active, deleted_at
                FROM students WHERE id = ?
                """).setParameter(1, studentId).getResultStream().findFirst().orElse(null);
        if (r == null) throw new IllegalArgumentException("Student not found");
        if (r[4] != null) throw new IllegalStateException("Student is already in trash");
        String name = (String.valueOf(r[0]) + " " + String.valueOf(r[1])).trim();
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("attendanceRecords", scalarLong(
                "SELECT count(*) FROM attendance_records WHERE student_id = ? AND deleted_at IS NULL", studentId));
        counts.put("faceEmbeddings", scalarLong(
                "SELECT count(*) FROM student_face_embeddings WHERE student_id = ?", studentId));
        counts.put("enrollments", scalarLong(
                "SELECT count(*) FROM student_enrollments WHERE student_id = ?", studentId));
        counts.put("_active", Boolean.TRUE.equals(r[3]));
        return new Resolved("STUDENT", studentId, ((Number) r[2]).longValue(), name, counts, Map.of());
    }

    private Resolved resolveAttendance(long tenantId) {
        Object name = scalarObject("SELECT name FROM tenants WHERE id = ? AND deleted_at IS NULL", tenantId);
        if (name == null) throw new IllegalArgumentException("Institution not found");
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("sessions", scalarLong(
                "SELECT count(*) FROM attendance_sessions WHERE tenant_id = ? AND deleted_at IS NULL", tenantId));
        counts.put("records", scalarLong(
                "SELECT count(*) FROM attendance_records WHERE tenant_id = ? AND deleted_at IS NULL", tenantId));
        return new Resolved("ATTENDANCE", tenantId, tenantId,
                "Attendance — " + name, counts, Map.of());
    }

    private Resolved resolvePilot(long tenantId) {
        Object name = scalarObject("SELECT name FROM tenants WHERE id = ? AND deleted_at IS NULL", tenantId);
        if (name == null) throw new IllegalArgumentException("Institution not found");
        long subs = scalarLong(
                "SELECT count(*) FROM subscriptions WHERE tenant_id = ? AND deleted_at IS NULL AND status = 'TRIAL'",
                tenantId);
        if (subs == 0) {
            throw new IllegalStateException("Institution has no pending pilot to delete");
        }
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("subscriptions", subs);
        return new Resolved("PILOT", tenantId, tenantId, "Pilot — " + name, counts, Map.of());
    }

    private Resolved resolvePayment(long paymentId) {
        Object[] r = (Object[]) em.createNativeQuery("""
                SELECT p.tenant_id, t.name, p.razorpay_order_id IS NOT NULL, p.deleted_at
                FROM payments p JOIN tenants t ON t.id = p.tenant_id WHERE p.id = ?
                """).setParameter(1, paymentId).getResultStream().findFirst().orElse(null);
        if (r == null) throw new IllegalArgumentException("Payment not found");
        if (r[3] != null) throw new IllegalStateException("Payment is already in trash");
        if (!Boolean.TRUE.equals(r[2])) {
            throw new IllegalArgumentException("Only test-mode payments (Razorpay checkout) can be deleted");
        }
        Map<String, Object> counts = Map.of("payments", 1);
        return new Resolved("PAYMENT", paymentId, ((Number) r[0]).longValue(),
                "Payment #" + paymentId + " — " + r[1], counts, Map.of());
    }

    // ── Soft-delete effects & restore ───────────────────────────────────────

    private void applySoftDelete(Resolved r, LocalDateTime now) {
        switch (r.type) {
            case "INSTITUTION" -> exec(
                    "UPDATE tenants SET deleted_at = ? WHERE id = ? AND deleted_at IS NULL", now, r.entityId);
            case "USER" -> exec(
                    "UPDATE users SET deleted_at = ?, enabled = false WHERE id = ? AND deleted_at IS NULL",
                    now, r.entityId);
            case "STUDENT" -> exec(
                    "UPDATE students SET deleted_at = ?, active = false WHERE id = ? AND deleted_at IS NULL",
                    now, r.entityId);
            case "ATTENDANCE" -> {
                exec("UPDATE attendance_sessions SET deleted_at = ? WHERE tenant_id = ? AND deleted_at IS NULL",
                        now, r.entityId);
                exec("UPDATE attendance_records SET deleted_at = ? WHERE tenant_id = ? AND deleted_at IS NULL",
                        now, r.entityId);
            }
            case "PILOT" -> exec(
                    "UPDATE subscriptions SET deleted_at = ? WHERE tenant_id = ? AND deleted_at IS NULL",
                    now, r.entityId);
            case "PAYMENT" -> exec(
                    "UPDATE payments SET deleted_at = ? WHERE id = ? AND deleted_at IS NULL",
                    now, r.entityId);
        }
    }

    private void restore(TrashItem t) {
        Long id = t.getEntityId();
        Map<String, Object> state = t.getCounts() == null ? Map.of() : t.getCounts();
        switch (t.getEntityType()) {
            case "INSTITUTION" -> exec("UPDATE tenants SET deleted_at = NULL WHERE id = ?", id);
            case "USER" -> exec(
                    "UPDATE users SET deleted_at = NULL, enabled = ? WHERE id = ?",
                    Boolean.TRUE.equals(state.get("_enabled")), id);
            case "STUDENT" -> exec(
                    "UPDATE students SET deleted_at = NULL, active = ? WHERE id = ?",
                    Boolean.TRUE.equals(state.get("_active")), id);
            case "ATTENDANCE" -> {
                exec("UPDATE attendance_sessions SET deleted_at = NULL WHERE tenant_id = ?", id);
                exec("UPDATE attendance_records SET deleted_at = NULL WHERE tenant_id = ?", id);
            }
            case "PILOT" -> exec("UPDATE subscriptions SET deleted_at = NULL WHERE tenant_id = ?", id);
            case "PAYMENT" -> exec("UPDATE payments SET deleted_at = NULL WHERE id = ?", id);
        }
    }

    // ── Hard purge routines (FK-safe order, single transaction) ─────────────

    private void purgeInstitution(long tenantId, Map<String, Object> out) {
        // Attendance tree
        out.put("attendance_disputes", del("DELETE FROM attendance_disputes WHERE tenant_id = ?", tenantId));
        out.put("attendance_override_audit", del("DELETE FROM attendance_override_audit WHERE tenant_id = ?", tenantId));
        out.put("attendance_records", del("DELETE FROM attendance_records WHERE tenant_id = ?", tenantId));
        out.put("capture_photo_warnings", del("DELETE FROM capture_photo_warnings WHERE tenant_id = ?", tenantId));
        out.put("late_capture_audit", del("DELETE FROM late_capture_audit WHERE tenant_id = ?", tenantId));
        out.put("erp_sync_records", del("DELETE FROM erp_sync_records WHERE tenant_id = ?", tenantId));
        out.put("attendance_sessions", del("DELETE FROM attendance_sessions WHERE tenant_id = ?", tenantId));
        // On-duty
        out.put("on_duty_session_choices", del("DELETE FROM on_duty_session_choices WHERE tenant_id = ?", tenantId));
        out.put("on_duty_selections", del("DELETE FROM on_duty_selections WHERE tenant_id = ?", tenantId));
        out.put("on_duty_events", del("DELETE FROM on_duty_events WHERE tenant_id = ?", tenantId));
        out.put("on_duty_teacher_quotas", del("DELETE FROM on_duty_teacher_quotas WHERE tenant_id = ?", tenantId));
        // Classes & timetable
        out.put("class_sessions", del("DELETE FROM class_sessions WHERE tenant_id = ?", tenantId));
        out.put("timetable_slots", del("DELETE FROM timetable_slots WHERE tenant_id = ?", tenantId));
        out.put("holidays", del("DELETE FROM holidays WHERE tenant_id = ?", tenantId));
        // Student tree
        out.put("student_enrollments", del("DELETE FROM student_enrollments WHERE tenant_id = ?", tenantId));
        out.put("class_roster_entries", del("DELETE FROM class_roster_entries WHERE tenant_id = ?", tenantId));
        out.put("faculty_subject_assignments", del("DELETE FROM faculty_subject_assignments WHERE tenant_id = ?", tenantId));
        out.put("student_face_embeddings", del("DELETE FROM student_face_embeddings WHERE tenant_id = ?", tenantId));
        out.put("student_leaves", del("DELETE FROM student_leaves WHERE tenant_id = ?", tenantId));
        out.put("guardian_links", del("DELETE FROM guardian_links WHERE tenant_id = ?", tenantId));
        out.put("portal_claim_requests", del("DELETE FROM portal_claim_requests WHERE tenant_id = ?", tenantId));
        out.put("notification_dispatches", del("DELETE FROM notification_dispatches WHERE tenant_id = ?", tenantId));
        out.put("invites", del("DELETE FROM invites WHERE tenant_id = ?", tenantId));
        out.put("students", del("DELETE FROM students WHERE tenant_id = ?", tenantId));
        out.put("class_sections", del("DELETE FROM class_sections WHERE tenant_id = ?", tenantId));
        out.put("subjects", del("DELETE FROM subjects WHERE tenant_id = ?", tenantId));
        out.put("cameras", del("DELETE FROM cameras WHERE tenant_id = ?", tenantId));
        out.put("rooms", del("DELETE FROM rooms WHERE tenant_id = ?", tenantId));
        out.put("academic_terms", del("DELETE FROM academic_terms WHERE tenant_id = ?", tenantId));
        // Billing & integrations
        out.put("invoices", del("DELETE FROM invoices WHERE tenant_id = ?", tenantId));
        out.put("payments", del("DELETE FROM payments WHERE tenant_id = ?", tenantId));
        out.put("subscriptions", del("DELETE FROM subscriptions WHERE tenant_id = ?", tenantId));
        out.put("plan_change_events", del("DELETE FROM plan_change_events WHERE tenant_id = ?", tenantId));
        out.put("api_key_access_log", del("DELETE FROM api_key_access_log WHERE tenant_id = ?", tenantId));
        out.put("api_keys", del("DELETE FROM api_keys WHERE tenant_id = ?", tenantId));
        out.put("webhook_deliveries", del("DELETE FROM webhook_deliveries WHERE tenant_id = ?", tenantId));
        out.put("webhook_endpoints", del("DELETE FROM webhook_endpoints WHERE tenant_id = ?", tenantId));
        // Settings, mail, audit
        out.put("institution_settings", del("DELETE FROM institution_settings WHERE tenant_id = ?", tenantId));
        out.put("join_requests", del("DELETE FROM join_requests WHERE tenant_id = ?", tenantId));
        out.put("email_outbox", del("DELETE FROM email_outbox WHERE tenant_id = ?", tenantId));
        out.put("email_verification_tokens", del("DELETE FROM email_verification_tokens WHERE tenant_id = ?", tenantId));
        out.put("password_reset_tokens", del("DELETE FROM password_reset_tokens WHERE tenant_id = ?", tenantId));
        out.put("notification_preferences", del("DELETE FROM notification_preferences WHERE tenant_id = ?", tenantId));
        out.put("purge_reports", del("DELETE FROM purge_reports WHERE tenant_id = ?", tenantId));
        em.createNativeQuery("SET LOCAL classsight.allow_audit_purge = 'on'").executeUpdate();
        out.put("audit_log", del("DELETE FROM audit_log WHERE tenant_id = ?", tenantId));
        out.put("auth_events", del("DELETE FROM auth_events WHERE tenant_id = ?", tenantId));
        out.put("refresh_tokens", del("DELETE FROM refresh_tokens WHERE tenant_id = ?", tenantId));
        out.put("two_factor_challenges", del("DELETE FROM two_factor_challenges WHERE tenant_id = ?", tenantId));
        out.put("user_totp", del("DELETE FROM user_totp WHERE tenant_id = ?", tenantId));
        out.put("totp_recovery_codes", del(
                "DELETE FROM totp_recovery_codes WHERE user_id IN (SELECT id FROM users WHERE tenant_id = ?)",
                tenantId));
        out.put("users", del("DELETE FROM users WHERE tenant_id = ?", tenantId));
        out.put("tenants", del("DELETE FROM tenants WHERE id = ?", tenantId));
    }

    private void purgeUser(long userId, Map<String, Object> out) {
        Object tid = scalarObject("SELECT tenant_id FROM users WHERE id = ?", userId);
        Long tenantId = tid == null ? null : ((Number) tid).longValue();
        String tenantCond = tenantId == null ? "tenant_id IS NULL" : "tenant_id = " + tenantId;
        // Credential / session rows keyed by user
        out.put("refresh_tokens", del("DELETE FROM refresh_tokens WHERE user_id = ?", userId));
        out.put("user_totp", del("DELETE FROM user_totp WHERE user_id = ?", userId));
        out.put("totp_recovery_codes", del("DELETE FROM totp_recovery_codes WHERE user_id = ?", userId));
        out.put("email_verification_tokens", del("DELETE FROM email_verification_tokens WHERE user_id = ?", userId));
        out.put("password_reset_tokens", del("DELETE FROM password_reset_tokens WHERE user_id = ?", userId));
        out.put("two_factor_challenges", del("DELETE FROM two_factor_challenges WHERE user_id = ?", userId));
        // Rows where the user is the subject (NOT NULL teacher/faculty refs)
        out.put("teacher_leaves", del("DELETE FROM teacher_leaves WHERE teacher_id = ?", userId));
        out.put("timetable_slots", del("DELETE FROM timetable_slots WHERE teacher_id = ?", userId));
        out.put("faculty_subject_assignments", del("DELETE FROM faculty_subject_assignments WHERE faculty_id = ?", userId));
        out.put("on_duty_teacher_quotas", del("DELETE FROM on_duty_teacher_quotas WHERE teacher_id = ?", userId));
        out.put("on_duty_selections", del("DELETE FROM on_duty_selections WHERE teacher_id = ?", userId));
        out.put("guardian_links", del("DELETE FROM guardian_links WHERE parent_user_id = ?", userId));
        out.put("portal_claim_requests", del("DELETE FROM portal_claim_requests WHERE user_id = ?", userId));
        // Class sessions taught by this user (children first)
        List<Long> csIds = ids(
                "SELECT id FROM class_sessions WHERE " + tenantCond + " AND teacher_id = ?",
                userId);
        if (!csIds.isEmpty()) {
            String csIn = placeholders(csIds);
            out.put("linked_session_refs", execCount(
                    "UPDATE class_sessions SET linked_session_id = NULL WHERE linked_session_id IN (" + csIn + ")",
                    csIds.toArray()));
            out.put("on_duty_session_choices", delIn(
                    "DELETE FROM on_duty_session_choices WHERE class_session_id IN (" + csIn + ")", csIds));
            out.put("class_sessions_taught", delIn(
                    "DELETE FROM class_sessions WHERE id IN (" + csIn + ")", csIds));
        }
        // Attendance sessions conducted by this user (or attached to deleted class sessions)
        String sWhere = "faculty_id = ?" + (csIds.isEmpty() ? ""
                : " OR class_session_id IN (" + placeholders(csIds) + ")");
        List<Object> sParams = new ArrayList<>();
        sParams.add(userId);
        sParams.addAll(csIds);
        List<Long> sids = ids("SELECT id FROM attendance_sessions WHERE " + tenantCond
                + " AND (" + sWhere + ")", sParams.toArray());
        if (!sids.isEmpty()) {
            String in = placeholders(sids);
            List<Long> recordIds = ids(
                    "SELECT id FROM attendance_records WHERE session_id IN (" + in + ")", sids.toArray());
            List<Long> sessClassIds = ids(
                    "SELECT DISTINCT class_session_id FROM attendance_sessions WHERE id IN (" + in
                            + ") AND class_session_id IS NOT NULL", sids.toArray());
            if (!recordIds.isEmpty()) {
                String rIn = placeholders(recordIds);
                out.put("attendance_disputes", delIn(
                        "DELETE FROM attendance_disputes WHERE attendance_record_id IN (" + rIn + ")",
                        recordIds));
                out.put("attendance_override_audit", delIn(
                        "DELETE FROM attendance_override_audit WHERE record_id IN (" + rIn + ") OR session_id IN ("
                                + in + ")", concat(recordIds, sids)));
            } else {
                out.put("attendance_override_audit", delIn(
                        "DELETE FROM attendance_override_audit WHERE session_id IN (" + in + ")", sids));
            }
            if (!sessClassIds.isEmpty()) {
                out.put("attendance_disputes_class", delIn(
                        "DELETE FROM attendance_disputes WHERE class_session_id IN ("
                                + placeholders(sessClassIds) + ")", sessClassIds));
            }
            out.put("attendance_records", delIn(
                    "DELETE FROM attendance_records WHERE session_id IN (" + in + ")", sids));
            out.put("capture_photo_warnings", delIn(
                    "DELETE FROM capture_photo_warnings WHERE attendance_session_id IN (" + in + ")", sids));
            out.put("late_capture_audit", delIn(
                    "DELETE FROM late_capture_audit WHERE attendance_session_id IN (" + in + ")", sids));
            out.put("erp_sync_records", delIn(
                    "DELETE FROM erp_sync_records WHERE session_id IN (" + in + ")", sids));
            out.put("attendance_sessions", delIn(
                    "DELETE FROM attendance_sessions WHERE id IN (" + in + ")", sids));
        }
        // Nullable actor references -> NULL out
        out.put("audit_log_actor", execCount(
                "UPDATE audit_log SET actor_user_id = NULL WHERE actor_user_id = ?", userId));
        out.put("auth_events_user", execCount(
                "UPDATE auth_events SET user_id = NULL WHERE user_id = ?", userId));
        out.put("plan_change_events_actor", execCount(
                "UPDATE plan_change_events SET actor_user_id = NULL WHERE actor_user_id = ?", userId));
        out.put("disputes_resolved_by", execCount(
                "UPDATE attendance_disputes SET resolved_by = NULL WHERE resolved_by = ?", userId));
        out.put("override_audit_modified_by", execCount(
                "UPDATE attendance_override_audit SET modified_by = NULL WHERE modified_by = ?", userId));
        out.put("capture_warnings_created_by", execCount(
                "UPDATE capture_photo_warnings SET created_by = NULL WHERE created_by = ?", userId));
        out.put("class_sections_teacher", execCount(
                "UPDATE class_sections SET class_teacher_id = NULL WHERE class_teacher_id = ?", userId));
        out.put("class_sessions_substitute", execCount(
                "UPDATE class_sessions SET substitute_teacher_id = NULL WHERE substitute_teacher_id = ?", userId));
        out.put("class_sessions_created_by", execCount(
                "UPDATE class_sessions SET created_by = NULL WHERE created_by = ?", userId));
        out.put("invites_invited_by", execCount(
                "UPDATE invites SET invited_by = NULL WHERE invited_by = ?", userId));
        out.put("join_requests_decided_by", execCount(
                "UPDATE join_requests SET decided_by = NULL WHERE decided_by = ?", userId));
        out.put("notifications_recipient", execCount(
                "UPDATE notification_dispatches SET recipient_user_id = NULL WHERE recipient_user_id = ?", userId));
        out.put("on_duty_events_created_by", execCount(
                "UPDATE on_duty_events SET created_by = NULL WHERE created_by = ?", userId));
        out.put("on_duty_events_removed_by", execCount(
                "UPDATE on_duty_events SET removed_by = NULL WHERE removed_by = ?", userId));
        out.put("student_leaves_approved_by", execCount(
                "UPDATE student_leaves SET approved_by = NULL WHERE approved_by = ?", userId));
        out.put("teacher_leaves_approved_by", execCount(
                "UPDATE teacher_leaves SET approved_by = NULL WHERE approved_by = ?", userId));
        out.put("portal_claims_decided_by", execCount(
                "UPDATE portal_claim_requests SET decided_by = NULL WHERE decided_by = ?", userId));
        out.put("api_keys_created_by", execCount(
                "UPDATE api_keys SET created_by = NULL WHERE created_by = ?", userId));
        out.put("students_consented_by", execCount(
                "UPDATE students SET consented_by = NULL WHERE consented_by = ?", userId));
        out.put("students_user_link", execCount(
                "UPDATE students SET user_id = NULL WHERE user_id = ?", userId));
        out.put("users", del("DELETE FROM users WHERE id = ?", userId));
    }

    private void purgeStudent(long studentId, Map<String, Object> out) {
        out.put("attendance_disputes", del("DELETE FROM attendance_disputes WHERE student_id = ?", studentId));
        out.put("attendance_override_audit", del("DELETE FROM attendance_override_audit WHERE student_id = ?", studentId));
        out.put("attendance_records", del("DELETE FROM attendance_records WHERE student_id = ?", studentId));
        out.put("class_roster_entries", del("DELETE FROM class_roster_entries WHERE student_id = ?", studentId));
        out.put("guardian_links", del("DELETE FROM guardian_links WHERE student_id = ?", studentId));
        out.put("invites", del("DELETE FROM invites WHERE student_id = ?", studentId));
        out.put("notification_dispatches", del("DELETE FROM notification_dispatches WHERE student_id = ?", studentId));
        out.put("on_duty_selections", del("DELETE FROM on_duty_selections WHERE student_id = ?", studentId));
        out.put("portal_claim_requests", del("DELETE FROM portal_claim_requests WHERE student_id = ?", studentId));
        out.put("student_enrollments", del("DELETE FROM student_enrollments WHERE student_id = ?", studentId));
        out.put("student_face_embeddings", del("DELETE FROM student_face_embeddings WHERE student_id = ?", studentId));
        out.put("student_leaves", del("DELETE FROM student_leaves WHERE student_id = ?", studentId));
        out.put("students", del("DELETE FROM students WHERE id = ?", studentId));
    }

    private void purgeAttendance(long tenantId, Map<String, Object> out) {
        out.put("attendance_disputes", del("DELETE FROM attendance_disputes WHERE tenant_id = ?", tenantId));
        out.put("attendance_override_audit", del("DELETE FROM attendance_override_audit WHERE tenant_id = ?", tenantId));
        out.put("attendance_records", del("DELETE FROM attendance_records WHERE tenant_id = ?", tenantId));
        out.put("capture_photo_warnings", del("DELETE FROM capture_photo_warnings WHERE tenant_id = ?", tenantId));
        out.put("late_capture_audit", del("DELETE FROM late_capture_audit WHERE tenant_id = ?", tenantId));
        out.put("erp_sync_records", del("DELETE FROM erp_sync_records WHERE tenant_id = ?", tenantId));
        out.put("attendance_sessions", del("DELETE FROM attendance_sessions WHERE tenant_id = ?", tenantId));
    }

    private void purgePilot(long tenantId, Map<String, Object> out) {
        out.put("subscriptions", del(
                "DELETE FROM subscriptions WHERE tenant_id = ? AND deleted_at IS NOT NULL", tenantId));
    }

    private void purgePayment(long paymentId, Map<String, Object> out) {
        out.put("payments", del("DELETE FROM payments WHERE id = ?", paymentId));
    }

    // ── MinIO object cleanup ────────────────────────────────────────────────

    private List<String> collectInstitutionObjectKeys(long tenantId) {
        List<String> keys = new ArrayList<>();
        keys.addAll(columnStrings("SELECT face_photo_path FROM students WHERE tenant_id = ? AND face_photo_path IS NOT NULL", tenantId));
        keys.addAll(sessionPhotoKeys(tenantId));
        return keys;
    }

    private List<String> collectStudentObjectKeys(long studentId) {
        return columnStrings("SELECT face_photo_path FROM students WHERE id = ? AND face_photo_path IS NOT NULL", studentId);
    }

    private List<String> collectAttendanceObjectKeys(long tenantId) {
        return sessionPhotoKeys(tenantId);
    }

    private List<String> sessionPhotoKeys(long tenantId) {
        List<String> keys = new ArrayList<>();
        keys.addAll(columnStrings(
                "SELECT captured_photo_path FROM attendance_sessions WHERE tenant_id = ? AND captured_photo_path IS NOT NULL",
                tenantId));
        @SuppressWarnings("unchecked")
        List<Object> multi = em.createNativeQuery(
                "SELECT captured_photo_paths FROM attendance_sessions WHERE tenant_id = ? AND captured_photo_paths IS NOT NULL")
                .setParameter(1, tenantId).getResultList();
        for (Object v : multi) {
            if (v == null) continue;
            String s = v.toString().trim();
            if (s.startsWith("[")) {
                try {
                    for (String k : objectMapper.readValue(s, String[].class)) {
                        if (k != null && !k.isBlank()) keys.add(k.trim());
                    }
                    continue;
                } catch (Exception ignored) { /* fall through to delimiter split */ }
            }
            for (String part : s.split("[,;\\s]+")) {
                if (!part.isBlank()) keys.add(part.trim());
            }
        }
        return keys;
    }

    private List<String> columnStrings(String sql, Object... params) {
        Query q = em.createNativeQuery(sql);
        for (int i = 0; i < params.length; i++) q.setParameter(i + 1, params[i]);
        List<String> out = new ArrayList<>();
        for (Object v : q.getResultList()) {
            if (v != null && !v.toString().isBlank()) out.add(v.toString().trim());
        }
        return out;
    }

    private int deleteObjects(List<String> keys) {
        StorageService storage = storageProvider.getIfAvailable();
        if (storage == null || keys.isEmpty()) return 0;
        int removed = 0;
        for (String key : keys.stream().distinct().toList()) {
            try {
                if (storage.exists(key)) {
                    storage.delete(key);
                    removed++;
                }
            } catch (IOException | RuntimeException e) {
                log.warn("Could not delete storage object {}: {}", key, e.getMessage());
            }
        }
        return removed;
    }

    // ── Owner-facing lists used by the delete UI ────────────────────────────

    @Transactional(readOnly = true)
    public Map<String, Object> users(Long tenantId, String q, int page, int size) {
        StringBuilder where = new StringBuilder("WHERE u.deleted_at IS NULL AND (t.id IS NULL OR t.deleted_at IS NULL)");
        List<Object> params = new ArrayList<>();
        if (tenantId != null) { where.append(" AND u.tenant_id = ?"); params.add(tenantId); }
        if (q != null && !q.isBlank()) {
            where.append(" AND (u.full_name ILIKE ? OR u.username ILIKE ?)");
            String like = "%" + q.trim() + "%";
            params.add(like); params.add(like);
        }
        long total = scalarLong("SELECT count(*) FROM users u LEFT JOIN tenants t ON t.id = u.tenant_id " + where, params.toArray());
        String sql = """
                SELECT u.id, u.full_name, u.username, u.role, u.tenant_id, t.name, u.enabled, u.created_at
                FROM users u LEFT JOIN tenants t ON t.id = u.tenant_id
                """ + where + " ORDER BY u.created_at DESC LIMIT ? OFFSET ?";
        List<Object> pp = new ArrayList<>(params);
        pp.add(size); pp.add(page * size);
        Query query = em.createNativeQuery(sql);
        for (int i = 0; i < pp.size(); i++) query.setParameter(i + 1, pp.get(i));
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        List<Map<String, Object>> items = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", num(r[0]));
            m.put("fullName", str(r[1]));
            m.put("username", str(r[2]));
            m.put("role", str(r[3]));
            m.put("tenantId", num(r[4]));
            m.put("institutionName", str(r[5]));
            m.put("enabled", Boolean.TRUE.equals(r[6]));
            m.put("createdAt", ts(r[7]));
            m.put("deletable", !"PLATFORM_OWNER".equals(str(r[3])));
            items.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items);
        out.put("total", total);
        out.put("page", page);
        out.put("size", size);
        return out;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> students(Long tenantId, String q, int page, int size) {
        StringBuilder where = new StringBuilder("WHERE s.deleted_at IS NULL AND t.deleted_at IS NULL");
        List<Object> params = new ArrayList<>();
        if (tenantId != null) { where.append(" AND s.tenant_id = ?"); params.add(tenantId); }
        if (q != null && !q.isBlank()) {
            where.append(" AND (s.first_name ILIKE ? OR s.last_name ILIKE ?)");
            String like = "%" + q.trim() + "%";
            params.add(like); params.add(like);
        }
        long total = scalarLong("SELECT count(*) FROM students s JOIN tenants t ON t.id = s.tenant_id " + where, params.toArray());
        String sql = """
                SELECT s.id, s.first_name, s.last_name, s.tenant_id, t.name, s.active, s.created_at
                FROM students s JOIN tenants t ON t.id = s.tenant_id
                """ + where + " ORDER BY s.created_at DESC LIMIT ? OFFSET ?";
        List<Object> pp = new ArrayList<>(params);
        pp.add(size); pp.add(page * size);
        Query query = em.createNativeQuery(sql);
        for (int i = 0; i < pp.size(); i++) query.setParameter(i + 1, pp.get(i));
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        List<Map<String, Object>> items = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", num(r[0]));
            m.put("name", (str(r[1]) + " " + str(r[2])).trim());
            m.put("tenantId", num(r[3]));
            m.put("institutionName", str(r[4]));
            m.put("active", Boolean.TRUE.equals(r[5]));
            m.put("createdAt", ts(r[6]));
            items.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items);
        out.put("total", total);
        out.put("page", page);
        out.put("size", size);
        return out;
    }

    // ── Institution export (roster + attendance CSVs in a ZIP) ──────────────

    @Transactional(readOnly = true)
    public byte[] exportInstitution(long tenantId) {
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(buffer)) {
                zip.putNextEntry(new ZipEntry("roster.csv"));
                zip.write(rosterCsv(tenantId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
                zip.putNextEntry(new ZipEntry("attendance.csv"));
                zip.write(attendanceCsv(tenantId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            return buffer.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not build institution export", e);
        }
    }

    private String rosterCsv(long tenantId) {
        StringBuilder sb = new StringBuilder("student_id,roll_number,first_name,last_name,active,created_at\n");
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                SELECT id, roll_number, first_name, last_name, active, created_at
                FROM students WHERE tenant_id = ? ORDER BY id
                """).setParameter(1, tenantId).getResultList();
        for (Object[] r : rows) {
            sb.append(num(r[0])).append(',').append(csv(r[1])).append(',')
                    .append(csv(r[2])).append(',').append(csv(r[3])).append(',')
                    .append(Boolean.TRUE.equals(r[4])).append(',').append(ts(r[5])).append('\n');
        }
        return sb.toString();
    }

    private String attendanceCsv(long tenantId) {
        StringBuilder sb = new StringBuilder(
                "record_id,session_id,session_created_at,student_id,roll_number,status,review_status,created_at\n");
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                SELECT r.id, r.session_id, s.created_at, r.student_id, st.roll_number,
                       r.status, r.review_status, r.created_at
                FROM attendance_records r
                JOIN attendance_sessions s ON s.id = r.session_id
                JOIN students st ON st.id = r.student_id
                WHERE r.tenant_id = ? ORDER BY r.id
                """).setParameter(1, tenantId).getResultList();
        for (Object[] r : rows) {
            sb.append(num(r[0])).append(',').append(num(r[1])).append(',').append(ts(r[2])).append(',')
                    .append(num(r[3])).append(',').append(csv(r[4])).append(',')
                    .append(csv(r[5])).append(',').append(csv(r[6])).append(',').append(ts(r[7])).append('\n');
        }
        return sb.toString();
    }

    private static String csv(Object v) {
        if (v == null) return "";
        String s = v.toString();
        return s.contains(",") || s.contains("\"") || s.contains("\n")
                ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }

    // ── SQL helpers ─────────────────────────────────────────────────────────

    private int del(String sql, Object... params) {
        return exec(sql, params);
    }

    private int execCount(String sql, Object... params) {
        return exec(sql, params);
    }

    private int exec(String sql, Object... params) {
        Query q = em.createNativeQuery(sql);
        for (int i = 0; i < params.length; i++) q.setParameter(i + 1, params[i]);
        return q.executeUpdate();
    }

    private int delIn(String sql, List<Long> ids) {
        return exec(sql, ids.toArray());
    }

    private List<Long> ids(String sql, Object... params) {
        Query q = em.createNativeQuery(sql);
        for (int i = 0; i < params.length; i++) q.setParameter(i + 1, params[i]);
        List<Long> out = new ArrayList<>();
        for (Object v : q.getResultList()) {
            if (v != null) out.add(((Number) v).longValue());
        }
        return out;
    }

    private static String placeholders(List<Long> ids) {
        return String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
    }

    private static List<Long> concat(List<Long> a, List<Long> b) {
        List<Long> all = new ArrayList<>(a);
        all.addAll(b);
        return all;
    }

    private long scalarLong(String sql, Object... params) {
        Object v = scalarObject(sql, params);
        return v == null ? 0 : ((Number) v).longValue();
    }

    private Object scalarObject(String sql, Object... params) {
        Query q = em.createNativeQuery(sql);
        for (int i = 0; i < params.length; i++) q.setParameter(i + 1, params[i]);
        return q.getResultStream().findFirst().orElse(null);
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
        if (v instanceof java.sql.Timestamp t) return t.toLocalDateTime().toString();
        return v.toString();
    }
}
