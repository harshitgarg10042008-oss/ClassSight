package com.classsight.controller;

import com.classsight.entity.Invite;
import com.classsight.entity.User;
import com.classsight.repository.UserRepository;
import com.classsight.security.ClientIpResolver;
import com.classsight.security.TenantContext;
import com.classsight.service.InviteService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Tenant admin invite management. /admin/** is already restricted to
 * INSTITUTION_ADMIN + HOD in SecurityConfig; role-vs-role rules (HOD may only
 * invite TEACHER/STUDENT) are enforced in InviteService.
 */
@RestController
@RequestMapping("/admin/invites")
public class AdminInviteController {

    public record CreateInviteRequest(
            @NotBlank @Email String email,
            @NotBlank String role,
            Long studentId,
            String relation) {}

    public record InviteDto(
            Long id,
            String email,
            String role,
            String status,
            LocalDateTime expiresAt,
            LocalDateTime acceptedAt,
            LocalDateTime createdAt,
            Long studentId,
            String relation) {
        static InviteDto from(Invite i) {
            return new InviteDto(i.getId(), i.getEmail(), i.getRole(),
                    i.getStatus().name(), i.getExpiresAt(), i.getAcceptedAt(), i.getCreatedAt(),
                    i.getStudentId(), i.getRelation());
        }
    }

    private final InviteService inviteService;
    private final UserRepository userRepository;
    private final ClientIpResolver clientIpResolver;

    public AdminInviteController(InviteService inviteService, UserRepository userRepository,
                                 ClientIpResolver clientIpResolver) {
        this.inviteService = inviteService;
        this.userRepository = userRepository;
        this.clientIpResolver = clientIpResolver;
    }

    @PostMapping
    public ResponseEntity<?> create(@Valid @RequestBody CreateInviteRequest body,
                                    Authentication authentication, HttpServletRequest request) {
        Long tenantId = TenantContext.requireTenantId();
        User actor = currentUser(authentication);
        Invite invite = inviteService.createInvite(tenantId, actor.getId(), actor.getRole().name(),
                body.email(), body.role(), body.studentId(), body.relation(), "invite",
                clientIpResolver.resolve(request), request.getHeader("User-Agent"));
        return ResponseEntity.status(HttpStatus.CREATED).body(InviteDto.from(invite));
    }

    @GetMapping
    public List<InviteDto> list() {
        Long tenantId = TenantContext.requireTenantId();
        return inviteService.listForTenant(tenantId).stream().map(InviteDto::from).toList();
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> revoke(@PathVariable Long id, HttpServletRequest request) {
        Invite invite = inviteService.revoke(id, clientIpResolver.resolve(request), request.getHeader("User-Agent"));
        return ResponseEntity.ok(Map.of("status", invite.getStatus().name().toLowerCase(), "id", invite.getId()));
    }

    @PostMapping("/{id}/resend")
    public ResponseEntity<?> resend(@PathVariable Long id, HttpServletRequest request) {
        Invite invite = inviteService.resend(id, clientIpResolver.resolve(request), request.getHeader("User-Agent"));
        return ResponseEntity.ok(InviteDto.from(invite));
    }

    private User currentUser(Authentication authentication) {
        String username = authentication != null ? authentication.getName() : null;
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalStateException("Authenticated user not found"));
    }
}
