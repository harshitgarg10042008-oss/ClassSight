package com.classsight.service;

import com.classsight.entity.AuthEvent;
import com.classsight.entity.Invite;
import com.classsight.entity.Tenant;
import com.classsight.entity.User;
import com.classsight.entity.Student;
import com.classsight.exception.ForbiddenException;
import com.classsight.exception.ResourceNotFoundException;
import com.classsight.repository.InviteRepository;
import com.classsight.repository.StudentRepository;
import com.classsight.repository.TenantRepository;
import com.classsight.repository.UserRepository;
import com.classsight.security.PasswordPolicy;
import com.classsight.security.PasswordUpgradeService;
import com.classsight.security.SecureTokens;
import com.classsight.security.TenantContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Tenant-scoped invites. Role rules: INSTITUTION_ADMIN may invite any invitable role;
 * HOD may invite only TEACHER/STUDENT; nobody can invite PLATFORM_OWNER.
 * Raw tokens exist only inside the rendered invite email (encrypted outbox secret).
 */
@Service
public class InviteService {

    public static final Set<String> INVITABLE_ROLES = Set.of("INSTITUTION_ADMIN", "HOD", "TEACHER", "STUDENT", "PARENT");
    private static final Set<String> HOD_INVITABLE_ROLES = Set.of("TEACHER", "STUDENT");
    private static final java.time.Duration INVITE_TTL = java.time.Duration.ofDays(7);

    private final InviteRepository inviteRepository;
    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final EmailOutboxService emailOutboxService;
    private final AuthEventService authEventService;
    private final PasswordUpgradeService passwordUpgradeService;
    private final StudentRepository studentRepository;
    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;

    @Autowired(required = false)
    private PlanGuard planGuard;

    public InviteService(
            InviteRepository inviteRepository,
            UserRepository userRepository,
            TenantRepository tenantRepository,
            EmailOutboxService emailOutboxService,
            AuthEventService authEventService,
            PasswordUpgradeService passwordUpgradeService,
            StudentRepository studentRepository,
            JdbcTemplate jdbcTemplate,
            Clock clock) {
        this.inviteRepository = inviteRepository;
        this.userRepository = userRepository;
        this.tenantRepository = tenantRepository;
        this.emailOutboxService = emailOutboxService;
        this.authEventService = authEventService;
        this.passwordUpgradeService = passwordUpgradeService;
        this.studentRepository = studentRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /** Role authorization rule, package-visible for unit tests. */
    static void assertCanInvite(String actorRole, String targetRole) {
        String target = targetRole == null ? "" : targetRole.trim().toUpperCase(Locale.ROOT);
        if (!INVITABLE_ROLES.contains(target)) {
            throw new IllegalArgumentException("Role cannot be invited: " + targetRole);
        }
        String actor = actorRole == null ? "" : actorRole.trim().toUpperCase(Locale.ROOT);
        if ("INSTITUTION_ADMIN".equals(actor)) {
            return;
        }
        if ("HOD".equals(actor) && HOD_INVITABLE_ROLES.contains(target)) {
            return;
        }
        throw new ForbiddenException("Your role cannot invite " + target);
    }

    @Transactional
    public Invite createInvite(Long tenantId, Long invitedBy, String actorRole,
                               String email, String role, String ip, String userAgent) {
        return createInvite(tenantId, invitedBy, actorRole, email, role, null, null, "invite", ip, userAgent);
    }

    @Transactional
    public Invite createInvite(Long tenantId, Long invitedBy, String actorRole,
                               String email, String role, String emailTemplate,
                               String ip, String userAgent) {
        return createInvite(tenantId, invitedBy, actorRole, email, role, null, null,
                emailTemplate, ip, userAgent);
    }

    @Transactional
    public Invite createInvite(Long tenantId, Long invitedBy, String actorRole,
                               String email, String role, Long studentId, String relation,
                               String emailTemplate, String ip, String userAgent) {
        assertCanInvite(actorRole, role);
        String normalizedEmail = normalizeEmail(email);
        String normalizedRole = role.trim().toUpperCase(Locale.ROOT);
        if ("PARENT".equals(normalizedRole) && studentId == null) {
            throw new IllegalArgumentException("A student must be selected for a parent invitation");
        }
        Student targetStudent = null;
        if (studentId != null) {
            targetStudent = studentRepository.findById(studentId)
                    .filter(student -> tenantId.equals(student.getTenantId()))
                    .orElseThrow(() -> new ResourceNotFoundException("Student not found"));
            if (!Set.of("STUDENT", "PARENT").contains(normalizedRole)) {
                throw new IllegalArgumentException("Only student and parent invitations may target a student");
            }
        }
        ensureAdministratorCanEnroll(tenantId, normalizedRole);

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new IllegalArgumentException("A user with this email already exists");
        }

        // Idempotent: a still-pending invite for the same tenant+email is returned as-is.
        Optional<Invite> pending = inviteRepository
                .findByTenantIdAndEmailAndStatusOrderByCreatedAtDesc(tenantId, normalizedEmail, Invite.Status.PENDING);
        if (pending.isPresent()) {
            return pending.get();
        }
        enforceTeacherCapacity(tenantId, normalizedRole);

        LocalDateTime now = nowUtc();
        String rawToken = SecureTokens.generate();
        Invite invite = new Invite();
        invite.setTenantId(tenantId);
        invite.setEmail(normalizedEmail);
        invite.setRole(normalizedRole);
        invite.setTokenHash(SecureTokens.hash(rawToken));
        invite.setInvitedBy(invitedBy);
        invite.setExpiresAt(now.plus(INVITE_TTL));
        invite.setStatus(Invite.Status.PENDING);
        invite.setCreatedAt(now);
        invite.setStudentId(targetStudent == null ? null : targetStudent.getId());
        invite.setRelation(relation == null || relation.isBlank() ? "GUARDIAN" : relation.trim());
        Invite saved = inviteRepository.save(invite);

        sendInviteEmail(saved, rawToken, tenantId, emailTemplate);

        authEventService.record(tenantId, invitedBy, normalizedEmail,
                AuthEvent.EventType.INVITE_CREATED, ip, userAgent);
        return saved;
    }

    @Transactional(readOnly = true)
    public List<Invite> listForTenant(Long tenantId) {
        return inviteRepository.findByTenantIdOrderByCreatedAtDesc(tenantId);
    }

    @Transactional
    public Invite revoke(Long inviteId, String ip, String userAgent) {
        Invite invite = inviteRepository.findById(inviteId)
                .orElseThrow(() -> new ResourceNotFoundException("Invite not found"));
        if (invite.getStatus() == Invite.Status.ACCEPTED) {
            throw new IllegalArgumentException("Accepted invites cannot be revoked");
        }
        if (invite.getStatus() != Invite.Status.REVOKED) {
            invite.setStatus(Invite.Status.REVOKED);
            inviteRepository.save(invite);
            authEventService.record(invite.getTenantId(), null, invite.getEmail(),
                    AuthEvent.EventType.INVITE_REVOKED, ip, userAgent);
        }
        return invite;
    }

    /** Rotates the token, extends expiry to now+7d, and re-PENDINGs expired invites. */
    @Transactional
    public Invite resend(Long inviteId, String ip, String userAgent) {
        Invite invite = inviteRepository.findById(inviteId)
                .orElseThrow(() -> new ResourceNotFoundException("Invite not found"));
        if (invite.getStatus() == Invite.Status.ACCEPTED || invite.getStatus() == Invite.Status.REVOKED) {
            throw new IllegalArgumentException("This invite can no longer be resent");
        }

        LocalDateTime now = nowUtc();
        String rawToken = SecureTokens.generate();
        invite.setTokenHash(SecureTokens.hash(rawToken));
        invite.setExpiresAt(now.plus(INVITE_TTL));
        invite.setStatus(Invite.Status.PENDING);
        Invite saved = inviteRepository.save(invite);

        sendInviteEmail(saved, rawToken, saved.getTenantId(), "invite");
        authEventService.record(saved.getTenantId(), null, saved.getEmail(),
                AuthEvent.EventType.INVITE_CREATED, ip, userAgent);
        return saved;
    }

    /**
     * Public invite acceptance. Returns the created username; throws
     * IllegalArgumentException for any invalid/expired/used token (generic upstream).
     */
    @Transactional
    public String acceptInvite(String rawToken, String name, String requestedUsername,
                               String password, String ip, String userAgent) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalArgumentException("INVALID_TOKEN");
        }
        LocalDateTime now = nowUtc();
        Optional<Invite> found = inviteRepository.findByTokenHash(SecureTokens.hash(rawToken));
        if (found.isEmpty()) {
            throw new IllegalArgumentException("INVALID_TOKEN");
        }
        Invite invite = found.get();
        if (invite.getStatus() != Invite.Status.PENDING
                || invite.getExpiresAt() == null
                || !invite.getExpiresAt().isAfter(now)) {
            if (invite.getStatus() == Invite.Status.PENDING) {
                invite.setStatus(Invite.Status.EXPIRED);
                inviteRepository.save(invite);
            }
            throw new IllegalArgumentException("INVALID_TOKEN");
        }
        ensureAdministratorCanEnroll(invite.getTenantId(), invite.getRole());
        enforceTeacherCapacity(invite.getTenantId(), invite.getRole());

        if (userRepository.existsByEmail(invite.getEmail())) {
            throw new IllegalArgumentException("ACCOUNT_EXISTS");
        }

        String username = allocateUsername(requestedUsername, invite.getEmail());
        String violation = PasswordPolicy.violation(password, invite.getEmail(), username);
        if (violation != null) {
            throw new IllegalArgumentException("Password does not meet the policy (" + violation + ")");
        }

        User user = new User();
        user.setUsername(username);
        user.setPassword(passwordUpgradeService.encodeStrong(password));
        user.setFullName(name == null || name.isBlank() ? username : name.trim());
        user.setEmail(invite.getEmail());
        user.setRole(User.Role.valueOf(invite.getRole()));
        user.setTenantId(invite.getTenantId());
        user.setEnabled(true);
        user.setEmailVerified(true);
        user.setMustChangePassword(false);
        User saved = userRepository.save(user);

        if (invite.getStudentId() != null && "STUDENT".equals(invite.getRole())) {
            Student student = studentRepository.findById(invite.getStudentId())
                    .filter(candidate -> invite.getTenantId().equals(candidate.getTenantId()))
                    .orElseThrow(() -> new IllegalArgumentException("INVITE_STUDENT_UNAVAILABLE"));
            if (student.getUserId() != null) {
                throw new IllegalArgumentException("INVITE_STUDENT_ALREADY_LINKED");
            }
            student.setUserId(saved.getId());
            studentRepository.save(student);
        } else if (invite.getStudentId() != null && "PARENT".equals(invite.getRole())) {
            jdbcTemplate.update("""
                    INSERT INTO guardian_links
                        (tenant_id, parent_user_id, student_id, relation, guardian_consent_recorded, verified_at)
                    VALUES (?, ?, ?, ?, FALSE, ?)
                    ON CONFLICT (tenant_id, parent_user_id, student_id) DO NOTHING
                    """, invite.getTenantId(), saved.getId(), invite.getStudentId(),
                    invite.getRelation() == null ? "GUARDIAN" : invite.getRelation(), now);
        }

        invite.setStatus(Invite.Status.ACCEPTED);
        invite.setAcceptedAt(now);
        inviteRepository.save(invite);

        authEventService.record(invite.getTenantId(), saved.getId(), saved.getUsername(),
                AuthEvent.EventType.INVITE_ACCEPTED, ip, userAgent);

        String tenantName = tenantRepository.findById(invite.getTenantId())
                .map(Tenant::getName).orElse("");
        emailOutboxService.enqueue(invite.getTenantId(), saved.getEmail(), "welcome",
                Map.of(
                        "name", saved.getFullName(),
                        "tenantName", tenantName,
                        "role", saved.getRole().name(),
                        "actionPath", "/login"
                ),
                null);

        return saved.getUsername();
    }

    /** Public, enumeration-safe invite preview: only tenant name, role, masked email. */
    @Transactional(readOnly = true)
    public InviteInfo inviteInfo(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalArgumentException("INVALID_TOKEN");
        }
        Optional<Invite> found = inviteRepository.findByTokenHash(SecureTokens.hash(rawToken));
        if (found.isEmpty()) {
            throw new IllegalArgumentException("INVALID_TOKEN");
        }
        Invite invite = found.get();
        boolean usable = invite.getStatus() == Invite.Status.PENDING
                && invite.getExpiresAt() != null
                && invite.getExpiresAt().isAfter(nowUtc());
        if (!usable) {
            throw new IllegalArgumentException("INVALID_TOKEN");
        }
        String tenantName = tenantRepository.findById(invite.getTenantId())
                .map(Tenant::getName).orElse("");
        return new InviteInfo(tenantName, invite.getRole(), maskEmail(invite.getEmail()));
    }

    public record InviteInfo(String tenantName, String role, String emailMasked) {}

    private void enforceTeacherCapacity(Long tenantId, String role) {
        if (planGuard == null || !Set.of("TEACHER", "HOD").contains(role)) return;
        TenantContext.runWithTenant(tenantId, () -> planGuard.enforceResource("teachers", "FT04"));
    }

    private void ensureAdministratorCanEnroll(Long tenantId, String role) {
        if ("INSTITUTION_ADMIN".equals(role) && tenantRepository.findById(tenantId)
                .map(tenant -> Boolean.TRUE.equals(tenant.getRequireTwoFactorForAdmin()))
                .orElse(false)) {
            throw new IllegalArgumentException(
                    "Disable the administrator 2FA requirement before creating another administrator invite");
        }
    }

    void sendInviteEmail(Invite invite, String rawToken, Long tenantId) {
        sendInviteEmail(invite, rawToken, tenantId, "invite");
    }

    void sendInviteEmail(Invite invite, String rawToken, Long tenantId, String template) {
        String tenantName = tenantRepository.findById(tenantId)
                .map(Tenant::getName).orElse("");
        emailOutboxService.enqueue(tenantId, invite.getEmail(), template,
                Map.of(
                        "name", localPart(invite.getEmail()),
                        "role", invite.getRole(),
                        "tenantName", tenantName,
                        "actionPath", "/accept-invite?token="
                ),
                rawToken);
    }

    private String allocateUsername(String requested, String email) {
        String base = SignupService.usernameBase(requested, email);
        for (int i = 0; i < 50; i++) {
            String candidate = i == 0 ? base : base + "-" + i;
            if (!userRepository.existsByUsername(candidate)) {
                return candidate;
            }
        }
        return base + "-" + Integer.toHexString((int) (Math.random() * 0xffff));
    }

    static String normalizeEmail(String email) {
        if (email == null) {
            throw new IllegalArgumentException("Email is required");
        }
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty() || normalized.length() > 320 || !normalized.contains("@")) {
            throw new IllegalArgumentException("A valid email is required");
        }
        return normalized;
    }

    static String maskEmail(String email) {
        if (email == null) {
            return "";
        }
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        String local = email.substring(0, at);
        String domain = email.substring(at);
        String maskedLocal = local.length() <= 1 ? "*" : local.charAt(0) + "***";
        return maskedLocal + domain;
    }

    private static String localPart(String email) {
        int at = email == null ? -1 : email.indexOf('@');
        return at > 0 ? email.substring(0, at) : (email == null ? "" : email);
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
