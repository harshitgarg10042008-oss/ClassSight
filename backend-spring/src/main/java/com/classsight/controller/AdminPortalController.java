package com.classsight.controller;

import com.classsight.entity.User;
import com.classsight.exception.ResourceNotFoundException;
import com.classsight.repository.UserRepository;
import com.classsight.security.TenantContext;
import com.classsight.service.StudentPortalClaimService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
public class AdminPortalController {
    private final StudentPortalClaimService claims;
    private final JdbcTemplate jdbc;
    private final UserRepository userRepository;

    public AdminPortalController(StudentPortalClaimService claims, JdbcTemplate jdbc, UserRepository userRepository) {
        this.claims = claims;
        this.jdbc = jdbc;
        this.userRepository = userRepository;
    }

    @GetMapping("/admin/portal-claims")
    public List<Map<String, Object>> claims() {
        return claims.claims(TenantContext.requireTenantId());
    }

    @GetMapping("/admin/portal-users")
    public List<Map<String, Object>> portalUsers() {
        return jdbc.query("""
                SELECT id, username, email, role FROM users
                WHERE tenant_id = ? AND role IN ('STUDENT', 'PARENT')
                ORDER BY role, username
                """, (rs, row) -> Map.<String, Object>of(
                "id", rs.getLong("id"), "username", rs.getString("username"),
                "email", rs.getString("email"), "role", rs.getString("role")),
                TenantContext.requireTenantId());
    }

    @PostMapping("/admin/portal-claims/{id}/approve")
    public ResponseEntity<?> approveClaim(@PathVariable Long id, Principal principal) {
        User actor = currentUser(principal);
        claims.approveClaim(TenantContext.requireTenantId(), id, actor.getId());
        return ResponseEntity.ok(Map.of("status", "APPROVED", "id", id));
    }

    @PostMapping("/admin/portal-claims/{id}/reject")
    public ResponseEntity<?> rejectClaim(@PathVariable Long id, Principal principal,
                                         @RequestBody(required = false) Map<String, String> body) {
        User actor = currentUser(principal);
        claims.rejectClaim(TenantContext.requireTenantId(), id, actor.getId(),
                body == null ? null : body.get("note"));
        return ResponseEntity.ok(Map.of("status", "REJECTED", "id", id));
    }

    @GetMapping("/admin/guardian-links")
    public List<Map<String, Object>> guardianLinks() {
        Long tenantId = TenantContext.requireTenantId();
        return jdbc.query("""
                SELECT g.id, g.parent_user_id, p.username AS parent_username, p.email AS parent_email,
                       g.student_id, s.roll_number, s.first_name, s.last_name, g.relation,
                       g.guardian_consent_recorded, g.verified_at, g.created_at
                FROM guardian_links g
                JOIN users p ON p.id = g.parent_user_id AND p.tenant_id = g.tenant_id
                JOIN students s ON s.id = g.student_id AND s.tenant_id = g.tenant_id
                WHERE g.tenant_id = ? ORDER BY g.created_at DESC
                """, (rs, row) -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", rs.getLong("id"));
            item.put("parentUserId", rs.getLong("parent_user_id"));
            item.put("parentUsername", rs.getString("parent_username"));
            item.put("parentEmail", rs.getString("parent_email"));
            item.put("studentId", rs.getLong("student_id"));
            item.put("rollNumber", rs.getString("roll_number"));
            item.put("studentName", (rs.getString("first_name") + " " + rs.getString("last_name")).trim());
            item.put("relation", rs.getString("relation"));
            item.put("guardianConsentRecorded", rs.getBoolean("guardian_consent_recorded"));
            item.put("verifiedAt", rs.getTimestamp("verified_at") == null ? null : rs.getTimestamp("verified_at").toInstant().toString());
            item.put("createdAt", rs.getTimestamp("created_at").toInstant().toString());
            return item;
        }, tenantId);
    }

    @PostMapping("/admin/guardian-links")
    public ResponseEntity<?> createGuardianLink(@Valid @RequestBody GuardianLinkRequest body) {
        Long tenantId = TenantContext.requireTenantId();
        Integer parentExists = jdbc.queryForObject("""
                SELECT COUNT(*) FROM users WHERE id = ? AND tenant_id = ? AND role = 'PARENT'
                """, Integer.class, body.parentUserId(), tenantId);
        Integer studentExists = jdbc.queryForObject("""
                SELECT COUNT(*) FROM students WHERE id = ? AND tenant_id = ?
                """, Integer.class, body.studentId(), tenantId);
        if (parentExists == null || parentExists == 0 || studentExists == null || studentExists == 0) {
            throw new ResourceNotFoundException("Parent or student not found");
        }
        String relation = body.relation() == null || body.relation().isBlank() ? "GUARDIAN" : body.relation().trim();
        if (relation.length() > 40) throw new IllegalArgumentException("Relation is too long");
        Long id = jdbc.queryForObject("""
                INSERT INTO guardian_links
                    (tenant_id, parent_user_id, student_id, relation, guardian_consent_recorded, verified_at)
                VALUES (?, ?, ?, ?, ?, now())
                ON CONFLICT (tenant_id, parent_user_id, student_id)
                DO UPDATE SET relation = EXCLUDED.relation,
                              guardian_consent_recorded = EXCLUDED.guardian_consent_recorded,
                              verified_at = now()
                RETURNING id
                """, Long.class, tenantId, body.parentUserId(), body.studentId(), relation,
                Boolean.TRUE.equals(body.guardianConsentRecorded()));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", id, "status", "LINKED"));
    }

    @DeleteMapping("/admin/guardian-links/{id}")
    public ResponseEntity<?> deleteGuardianLink(@PathVariable Long id) {
        int deleted = jdbc.update("DELETE FROM guardian_links WHERE tenant_id = ? AND id = ?",
                TenantContext.requireTenantId(), id);
        if (deleted == 0) throw new ResourceNotFoundException("Guardian link not found");
        return ResponseEntity.noContent().build();
    }

    private User currentUser(Principal principal) {
        if (principal == null) throw new IllegalStateException("Authenticated actor required");
        return userRepository.findByUsername(principal.getName())
                .orElseThrow(() -> new IllegalStateException("Authenticated user not found"));
    }

    public record GuardianLinkRequest(@NotNull Long parentUserId, @NotNull Long studentId,
                                      String relation, Boolean guardianConsentRecorded) {}
}
