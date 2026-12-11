package com.classsight.service;

import com.classsight.entity.User;
import com.classsight.exception.ResourceNotFoundException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class StudentPortalClaimService {
    private final JdbcTemplate jdbc;

    public StudentPortalClaimService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public Map<String, Object> request(User user, ClaimRequest request) {
        if (user.getTenantId() == null || request == null || request.rollNumber() == null
                || request.rollNumber().isBlank()) {
            throw new IllegalArgumentException("Institution and roll number are required");
        }
        Long tenantId = user.getTenantId();
        if (request.institutionSlug() != null && !request.institutionSlug().isBlank()
                && jdbc.queryForList("SELECT id FROM tenants WHERE id = ? AND slug = ? AND status = 'ACTIVE'",
                Long.class, tenantId, request.institutionSlug().trim()).isEmpty()) {
            throw new ResourceNotFoundException("Institution not found");
        }
        Integer alreadyLinked = jdbc.queryForObject(
                "SELECT COUNT(*) FROM students WHERE tenant_id = ? AND user_id = ?", Integer.class, tenantId, user.getId());
        if (alreadyLinked != null && alreadyLinked > 0) {
            throw new IllegalArgumentException("This account is already linked to a student");
        }
        Long studentId = jdbc.query("""
                SELECT id FROM students WHERE tenant_id = ? AND lower(roll_number) = lower(?) AND active = TRUE
                """, rs -> rs.next() ? rs.getLong(1) : null, tenantId, request.rollNumber().trim());
        if (studentId == null) throw new ResourceNotFoundException("Student record not found");

        List<Map<String, Object>> pending = jdbc.queryForList("""
                SELECT id FROM portal_claim_requests WHERE tenant_id = ? AND user_id = ? AND status = 'PENDING'
                """, tenantId, user.getId());
        if (!pending.isEmpty()) return Map.of("id", pending.get(0).get("id"), "status", "PENDING");
        Long claimId = jdbc.queryForObject("""
                INSERT INTO portal_claim_requests (tenant_id, user_id, student_id)
                VALUES (?, ?, ?) RETURNING id
                """, Long.class, tenantId, user.getId(), studentId);
        return Map.of("id", claimId, "status", "PENDING");
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> claims(Long tenantId) {
        return jdbc.query("""
                SELECT c.id, c.user_id, u.username, u.email, c.student_id, s.roll_number,
                       c.status, c.note, c.requested_at, c.decided_at
                FROM portal_claim_requests c
                JOIN users u ON u.id = c.user_id AND u.tenant_id = c.tenant_id
                JOIN students s ON s.id = c.student_id AND s.tenant_id = c.tenant_id
                WHERE c.tenant_id = ? ORDER BY c.requested_at DESC LIMIT 200
                """, (rs, row) -> {
            Map<String, Object> value = new LinkedHashMap<>();
            value.put("id", rs.getLong("id"));
            value.put("userId", rs.getLong("user_id"));
            value.put("username", rs.getString("username"));
            value.put("email", rs.getString("email"));
            value.put("studentId", rs.getLong("student_id"));
            value.put("rollNumber", rs.getString("roll_number"));
            value.put("status", rs.getString("status"));
            value.put("note", rs.getString("note"));
            value.put("requestedAt", rs.getTimestamp("requested_at").toInstant().toString());
            value.put("decidedAt", rs.getTimestamp("decided_at") == null ? null : rs.getTimestamp("decided_at").toInstant().toString());
            return value;
        }, tenantId);
    }

    @Transactional
    public void approveClaim(Long tenantId, long claimId, Long adminUserId) {
        Claim claim = jdbc.query("""
                SELECT user_id, student_id, status FROM portal_claim_requests
                WHERE tenant_id = ? AND id = ? FOR UPDATE
                """, rs -> rs.next() ? new Claim(rs.getLong("user_id"), rs.getLong("student_id"), rs.getString("status")) : null,
                tenantId, claimId);
        if (claim == null) throw new ResourceNotFoundException("Claim request not found");
        if (!"PENDING".equals(claim.status())) throw new IllegalArgumentException("Claim request is no longer pending");
        Integer validUser = jdbc.queryForObject("""
                SELECT COUNT(*) FROM users WHERE id = ? AND tenant_id = ? AND role = 'STUDENT'
                """, Integer.class, claim.userId(), tenantId);
        if (validUser == null || validUser == 0) throw new ResourceNotFoundException("Student account not found");
        int linked = jdbc.update("""
                UPDATE students SET user_id = ? WHERE tenant_id = ? AND id = ? AND user_id IS NULL
                """, claim.userId(), tenantId, claim.studentId());
        if (linked == 0) throw new IllegalArgumentException("Student record is already linked");
        jdbc.update("""
                UPDATE portal_claim_requests SET status = 'APPROVED', decided_by = ?, decided_at = now()
                WHERE tenant_id = ? AND id = ? AND status = 'PENDING'
                """, adminUserId, tenantId, claimId);
    }

    @Transactional
    public void rejectClaim(Long tenantId, long claimId, Long adminUserId, String note) {
        int changed = jdbc.update("""
                UPDATE portal_claim_requests SET status = 'REJECTED', note = ?, decided_by = ?, decided_at = now()
                WHERE tenant_id = ? AND id = ? AND status = 'PENDING'
                """, note == null ? null : note.substring(0, Math.min(1000, note.length())),
                adminUserId, tenantId, claimId);
        if (changed == 0) {
            boolean exists = !jdbc.queryForList("SELECT id FROM portal_claim_requests WHERE tenant_id = ? AND id = ?",
                    tenantId, claimId).isEmpty();
            if (!exists) throw new ResourceNotFoundException("Claim request not found");
            throw new IllegalArgumentException("Claim request is no longer pending");
        }
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> parentStudents(Long parentUserId, Long tenantId) {
        return jdbc.query("""
                SELECT s.id AS student_id, s.roll_number, s.first_name, s.last_name,
                       COUNT(r.id) FILTER (WHERE a.id IS NOT NULL) AS total_count,
                       COUNT(r.id) FILTER (WHERE a.id IS NOT NULL AND r.status = 'PRESENT') AS present_count
                FROM guardian_links g
                JOIN students s ON s.id = g.student_id AND s.tenant_id = g.tenant_id
                LEFT JOIN attendance_records r ON r.student_id = s.id AND r.tenant_id = g.tenant_id
                LEFT JOIN attendance_sessions a ON a.id = r.session_id AND a.tenant_id = g.tenant_id
                    AND a.status = 'FINALIZED'
                WHERE g.tenant_id = ? AND g.parent_user_id = ?
                GROUP BY s.id, s.roll_number, s.first_name, s.last_name
                ORDER BY s.roll_number
                """, (rs, row) -> summaryMap(rs.getLong("student_id"), rs.getString("roll_number"),
                rs.getString("first_name"), rs.getString("last_name"),
                rs.getLong("total_count"), rs.getLong("present_count")), tenantId, parentUserId);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> parentSummary(Long parentUserId, Long tenantId, Long studentId) {
        return jdbc.query("""
                SELECT s.id AS student_id, s.roll_number, s.first_name, s.last_name,
                       COUNT(r.id) FILTER (WHERE a.id IS NOT NULL) AS total_count,
                       COUNT(r.id) FILTER (WHERE a.id IS NOT NULL AND r.status = 'PRESENT') AS present_count
                FROM guardian_links g
                JOIN students s ON s.id = g.student_id AND s.tenant_id = g.tenant_id
                LEFT JOIN attendance_records r ON r.student_id = s.id AND r.tenant_id = g.tenant_id
                LEFT JOIN attendance_sessions a ON a.id = r.session_id AND a.tenant_id = g.tenant_id
                    AND a.status = 'FINALIZED'
                WHERE g.tenant_id = ? AND g.parent_user_id = ? AND g.student_id = ?
                GROUP BY s.id, s.roll_number, s.first_name, s.last_name
                """, rs -> {
            if (!rs.next()) throw new ResourceNotFoundException("Student not found");
            return summaryMap(rs.getLong("student_id"), rs.getString("roll_number"),
                    rs.getString("first_name"), rs.getString("last_name"),
                    rs.getLong("total_count"), rs.getLong("present_count"));
        }, tenantId, parentUserId, studentId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> parentAlerts(Long parentUserId, Long tenantId, Long studentId) {
        Map<String, Object> summary = parentSummary(parentUserId, tenantId, studentId);
        if (!Boolean.TRUE.equals(summary.get("lowAttendance"))) return List.of();
        return List.of(Map.of(
                "type", "LOW_ATTENDANCE",
                "message", "Attendance is below the institution's 75% threshold.",
                "percentage", summary.get("overallPercentage")));
    }

    private static Map<String, Object> summaryMap(long studentId, String rollNumber, String firstName, String lastName,
                                                   long total, long present) {
        BigDecimal percentage = total == 0 ? BigDecimal.ZERO : BigDecimal.valueOf(present * 100.0 / total)
                .setScale(2, RoundingMode.HALF_UP);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("studentId", studentId);
        summary.put("rollNumber", rollNumber);
        summary.put("studentName", (firstName + " " + lastName).trim());
        summary.put("overallTotal", total);
        summary.put("overallPresent", present);
        summary.put("overallPercentage", percentage);
        summary.put("lowAttendance", total > 0 && percentage.doubleValue() < 75.0);
        return summary;
    }

    public record ClaimRequest(String institutionSlug, String rollNumber) {}
    private record Claim(long userId, long studentId, String status) {}
}
