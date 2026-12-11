package com.classsight.controller;

import com.classsight.entity.JoinRequest;
import com.classsight.entity.User;
import com.classsight.repository.UserRepository;
import com.classsight.security.ClientIpResolver;
import com.classsight.security.TenantContext;
import com.classsight.service.JoinRequestService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Tenant admin join-request review. /admin/** restricted to INSTITUTION_ADMIN + HOD;
 * HOD may only decide TEACHER/STUDENT requests (enforced in the services).
 */
@RestController
@RequestMapping("/admin/join-requests")
public class AdminJoinRequestController {

    public record RejectRequest(String note) {}

    public record JoinRequestDto(
            Long id,
            String name,
            String email,
            String requestedRole,
            String status,
            String note,
            LocalDateTime decidedAt,
            LocalDateTime createdAt) {
        static JoinRequestDto from(JoinRequest r) {
            return new JoinRequestDto(r.getId(), r.getName(), r.getEmail(), r.getRequestedRole(),
                    r.getStatus().name(), r.getNote(), r.getDecidedAt(), r.getCreatedAt());
        }
    }

    private final JoinRequestService joinRequestService;
    private final UserRepository userRepository;
    private final ClientIpResolver clientIpResolver;

    public AdminJoinRequestController(JoinRequestService joinRequestService, UserRepository userRepository,
                                      ClientIpResolver clientIpResolver) {
        this.joinRequestService = joinRequestService;
        this.userRepository = userRepository;
        this.clientIpResolver = clientIpResolver;
    }

    @GetMapping
    public List<JoinRequestDto> list(@RequestParam(value = "status", required = false) String status) {
        Long tenantId = TenantContext.requireTenantId();
        return joinRequestService.listForTenant(tenantId, status).stream()
                .map(JoinRequestDto::from).toList();
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<?> approve(@PathVariable Long id,
                                     Authentication authentication, HttpServletRequest request) {
        User actor = currentUser(authentication);
        JoinRequest updated = joinRequestService.approve(id, actor.getId(), actor.getRole().name(),
                clientIpResolver.resolve(request), request.getHeader("User-Agent"));
        return ResponseEntity.ok(JoinRequestDto.from(updated));
    }

    @PostMapping("/{id}/reject")
    public ResponseEntity<?> reject(@PathVariable Long id,
                                    @Valid @RequestBody(required = false) RejectRequest body,
                                    Authentication authentication, HttpServletRequest request) {
        User actor = currentUser(authentication);
        String note = body == null ? null : body.note();
        JoinRequest updated = joinRequestService.reject(id, note, actor.getId(),
                clientIpResolver.resolve(request), request.getHeader("User-Agent"));
        return ResponseEntity.ok(JoinRequestDto.from(updated));
    }

    private User currentUser(Authentication authentication) {
        String username = authentication != null ? authentication.getName() : null;
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalStateException("Authenticated user not found"));
    }
}
