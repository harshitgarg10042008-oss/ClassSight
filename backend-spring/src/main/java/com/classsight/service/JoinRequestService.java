package com.classsight.service;

import com.classsight.entity.AuthEvent;
import com.classsight.entity.JoinRequest;
import com.classsight.entity.Tenant;
import com.classsight.entity.User;
import com.classsight.exception.ResourceNotFoundException;
import com.classsight.repository.JoinRequestRepository;
import com.classsight.repository.TenantRepository;
import com.classsight.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Public join requests (TEACHER/STUDENT only) plus tenant-admin decisions.
 * Duplicates collapse silently; approval creates and emails an invite.
 */
@Service
public class JoinRequestService {

    private static final Set<String> REQUESTABLE_ROLES = Set.of("TEACHER", "STUDENT");
    private static final Set<String> ADMIN_NOTIFY_ROLES = Set.of("INSTITUTION_ADMIN", "HOD");

    private final JoinRequestRepository joinRequestRepository;
    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final InviteService inviteService;
    private final EmailOutboxService emailOutboxService;
    private final AuthEventService authEventService;
    private final Clock clock;

    public JoinRequestService(
            JoinRequestRepository joinRequestRepository,
            TenantRepository tenantRepository,
            UserRepository userRepository,
            InviteService inviteService,
            EmailOutboxService emailOutboxService,
            AuthEventService authEventService,
            Clock clock) {
        this.joinRequestRepository = joinRequestRepository;
        this.tenantRepository = tenantRepository;
        this.userRepository = userRepository;
        this.inviteService = inviteService;
        this.emailOutboxService = emailOutboxService;
        this.authEventService = authEventService;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /** Public tenant lookup used by the join form; only ACTIVE tenants resolve. */
    @Transactional(readOnly = true)
    public Tenant lookupActiveTenant(String slug) {
        if (slug == null || slug.isBlank()) {
            throw new ResourceNotFoundException("Institution not found");
        }
        return tenantRepository.findBySlug(slug.trim().toLowerCase(Locale.ROOT))
                .filter(t -> t.getStatus() == Tenant.TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found"));
    }

    /**
     * Creates a PENDING join request, emails the tenant admins, and records the event.
     * A duplicate PENDING request for the same tenant+email collapses silently.
     */
    @Transactional
    public void submit(String slug, String name, String email, String requestedRole,
                       String ip, String userAgent) {
        Tenant tenant = lookupActiveTenant(slug);
        String role = requestedRole == null ? "" : requestedRole.trim().toUpperCase(Locale.ROOT);
        if (!REQUESTABLE_ROLES.contains(role)) {
            throw new IllegalArgumentException("requestedRole must be TEACHER or STUDENT");
        }
        String normalizedEmail = InviteService.normalizeEmail(email);
        String normalizedName = name == null || name.isBlank() ? normalizedEmail : name.trim();
        if (normalizedName.length() > 255) {
            normalizedName = normalizedName.substring(0, 255);
        }

        if (joinRequestRepository.existsByTenantIdAndEmailAndStatus(
                tenant.getId(), normalizedEmail, JoinRequest.Status.PENDING)) {
            return; // silent collapse — caller still gets 202
        }

        LocalDateTime now = nowUtc();
        JoinRequest request = new JoinRequest();
        request.setTenantId(tenant.getId());
        request.setName(normalizedName);
        request.setEmail(normalizedEmail);
        request.setRequestedRole(role);
        request.setStatus(JoinRequest.Status.PENDING);
        request.setCreatedAt(now);
        joinRequestRepository.save(request);

        notifyTenantAdmins(tenant, request);

        authEventService.record(tenant.getId(), null, normalizedEmail,
                AuthEvent.EventType.JOIN_REQUESTED, ip, userAgent);
    }

    private void notifyTenantAdmins(Tenant tenant, JoinRequest request) {
        List<User> admins = userRepository.findByTenantId(tenant.getId()).stream()
                .filter(u -> u.getRole() != null && ADMIN_NOTIFY_ROLES.contains(u.getRole().name()))
                .toList();
        for (User admin : admins) {
            emailOutboxService.enqueue(tenant.getId(), admin.getEmail(), "join-request-notify",
                    Map.of(
                            "name", admin.getFullName() == null ? "" : admin.getFullName(),
                            "requesterName", request.getName(),
                            "requesterEmail", request.getEmail(),
                            "requestedRole", request.getRequestedRole(),
                            "tenantName", tenant.getName(),
                            "actionPath", "/app/admin/join-requests"
                    ),
                    null);
        }
    }

    @Transactional(readOnly = true)
    public List<JoinRequest> listForTenant(Long tenantId, String statusFilter) {
        if (statusFilter != null && !statusFilter.isBlank()) {
            try {
                JoinRequest.Status status = JoinRequest.Status.valueOf(statusFilter.trim().toUpperCase(Locale.ROOT));
                return joinRequestRepository.findByTenantIdAndStatusOrderByCreatedAtDesc(tenantId, status);
            } catch (IllegalArgumentException e) {
                return List.of();
            }
        }
        return joinRequestRepository.findByTenantIdOrderByCreatedAtDesc(tenantId);
    }

    /**
     * Approves a PENDING request: creates (and emails) an invite for the requested
     * role, marks the request APPROVED, and notifies the requester.
     */
    @Transactional
    public JoinRequest approve(Long requestId, Long actorUserId, String actorRole,
                               String ip, String userAgent) {
        JoinRequest request = joinRequestRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Join request not found"));
        if (request.getStatus() != JoinRequest.Status.PENDING) {
            throw new IllegalArgumentException("Join request is not pending");
        }

        InviteService.assertCanInvite(actorRole, request.getRequestedRole());

        LocalDateTime now = nowUtc();
        // Create the invite and send it with the join-approved template so the
        // requester gets one actionable email containing the accept link.
        inviteService.createInvite(request.getTenantId(), actorUserId, actorRole,
                request.getEmail(), request.getRequestedRole(), "join-approved", ip, userAgent);

        request.setStatus(JoinRequest.Status.APPROVED);
        request.setDecidedBy(actorUserId);
        request.setDecidedAt(now);
        request.setNote(null);
        JoinRequest saved = joinRequestRepository.save(request);

        authEventService.record(request.getTenantId(), actorUserId, request.getEmail(),
                AuthEvent.EventType.JOIN_REQUEST_APPROVED, ip, userAgent);
        return saved;
    }

    @Transactional
    public JoinRequest reject(Long requestId, String note, Long actorUserId,
                              String ip, String userAgent) {
        JoinRequest request = joinRequestRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Join request not found"));
        if (request.getStatus() != JoinRequest.Status.PENDING) {
            throw new IllegalArgumentException("Join request is not pending");
        }

        LocalDateTime now = nowUtc();
        request.setStatus(JoinRequest.Status.REJECTED);
        request.setDecidedBy(actorUserId);
        request.setDecidedAt(now);
        request.setNote(note == null || note.isBlank() ? null : note.trim().substring(0, Math.min(note.trim().length(), 1024)));
        JoinRequest saved = joinRequestRepository.save(request);

        authEventService.record(request.getTenantId(), actorUserId, request.getEmail(),
                AuthEvent.EventType.JOIN_REQUEST_REJECTED, ip, userAgent);

        String tenantName = tenantRepository.findById(request.getTenantId())
                .map(Tenant::getName).orElse("");
        emailOutboxService.enqueue(request.getTenantId(), request.getEmail(), "join-rejected",
                Map.of(
                        "name", request.getName(),
                        "tenantName", tenantName,
                        "note", request.getNote() == null ? "" : request.getNote()
                ),
                null);
        return saved;
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
