package com.classsight.controller;

import com.classsight.entity.User;
import com.classsight.repository.UserRepository;
import com.classsight.security.ClientIpResolver;
import com.classsight.service.AccountSecurityService;
import com.classsight.service.AuditLogService;
import com.classsight.service.TwoFactorService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Platform-owner account & security endpoints under /api/owner/settings/**.
 * SecurityConfig requires ROLE_PLATFORM_OWNER on all /api/owner/** paths.
 */
@RestController
@RequestMapping("/api/owner/settings")
public class OwnerSettingsController {

    public record PasswordChangeBody(@NotBlank String currentPassword, @NotBlank String newPassword) {}
    public record ReauthBody(@NotBlank String password, @NotBlank String code) {}
    public record TotpCodeBody(@NotBlank String code) {}
    public record ProfileUpdateBody(@NotBlank String fullName, @NotBlank String currentPassword) {}

    private final UserRepository userRepository;
    private final TwoFactorService twoFactorService;
    private final AccountSecurityService securityService;
    private final AuditLogService auditLogService;
    private final ClientIpResolver clientIpResolver;
    private final com.classsight.security.PasswordUpgradeService passwordUpgradeService;

    @Value("${OWNER_EMAIL:harshit77.edu@gmail.com}")
    private String ownerEmailConfig;

    public OwnerSettingsController(
            UserRepository userRepository,
            TwoFactorService twoFactorService,
            AccountSecurityService securityService,
            AuditLogService auditLogService,
            ClientIpResolver clientIpResolver,
            com.classsight.security.PasswordUpgradeService passwordUpgradeService) {
        this.userRepository = userRepository;
        this.twoFactorService = twoFactorService;
        this.securityService = securityService;
        this.auditLogService = auditLogService;
        this.clientIpResolver = clientIpResolver;
        this.passwordUpgradeService = passwordUpgradeService;
    }

    @GetMapping("/profile")
    public ResponseEntity<Map<String, Object>> profile(Authentication authentication) {
        User owner = requireOwner(authentication);
        String email = (owner.getEmail() != null && !owner.getEmail().isBlank())
                ? owner.getEmail()
                : ownerEmailConfig;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("fullName", owner.getFullName());
        out.put("username", owner.getUsername());
        out.put("email", email);
        out.put("roleLabel", "Platform owner");
        out.put("twoFactorEnabled", twoFactorService.isEnabled(owner));
        return ResponseEntity.ok(out);
    }

    @PatchMapping("/profile")
    public ResponseEntity<?> updateProfile(
            @Valid @RequestBody ProfileUpdateBody body,
            Authentication authentication,
            HttpServletRequest request) {
        User owner = requireOwner(authentication);
        String ip = clientIpResolver.resolve(request);
        if (!userRepository.findById(owner.getId()).isPresent()) {
            return ResponseEntity.notFound().build();
        }
        String trimmed = body.fullName().trim();
        if (trimmed.isEmpty() || trimmed.length() > 120) {
            return ResponseEntity.badRequest().body(Map.of("message", "Display name must be 1 to 120 characters."));
        }
        if (!passwordUpgradeService.matches(body.currentPassword(), owner.getPassword())) {
            return ResponseEntity.status(401).body(Map.of("message", "Current password was not accepted."));
        }
        owner.setFullName(trimmed);
        userRepository.save(owner);
        auditLogService.record(null, owner.getId(), "OWNER_PROFILE_UPDATED", "User",
                owner.getId(), Map.of("field", "fullName"), ip);
        return profile(authentication);
    }

    @PostMapping("/change-password")
    public ResponseEntity<?> changePassword(
            @Valid @RequestBody PasswordChangeBody body,
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {
        User owner = requireOwner(authentication);
        return securityService.changePassword(
                owner, body.currentPassword(), body.newPassword(),
                clientIpResolver.resolve(request), request.getHeader("User-Agent"), response);
    }

    @GetMapping("/2fa")
    public ResponseEntity<?> twoFactorStatus(Authentication authentication) {
        User owner = requireOwner(authentication);
        return ResponseEntity.ok(Map.of(
                "enabled", twoFactorService.isEnabled(owner),
                "required", twoFactorService.isRequired(owner)));
    }

    @PostMapping("/2fa/recovery-codes/regenerate")
    public ResponseEntity<?> regenerateRecoveryCodes(
            @Valid @RequestBody ReauthBody body,
            Authentication authentication,
            HttpServletRequest request) {
        User owner = requireOwner(authentication);
        return securityService.regenerateRecoveryCodes(
                owner, body.password(), body.code(), clientIpResolver.resolve(request));
    }

    @PostMapping("/2fa/re-enroll")
    public ResponseEntity<?> startReEnrollment(
            @Valid @RequestBody ReauthBody body,
            Authentication authentication,
            HttpServletRequest request) {
        User owner = requireOwner(authentication);
        return securityService.startReEnrollment(
                owner, body.password(), body.code(), clientIpResolver.resolve(request));
    }

    @PostMapping("/2fa/re-enroll/confirm")
    public ResponseEntity<?> confirmReEnrollment(
            @Valid @RequestBody TotpCodeBody body,
            Authentication authentication,
            HttpServletRequest request) {
        User owner = requireOwner(authentication);
        return securityService.confirmReEnrollment(
                owner, body.code(), clientIpResolver.resolve(request));
    }

    @GetMapping("/sessions")
    public ResponseEntity<?> listSessions(Authentication authentication, HttpServletRequest request) {
        User owner = requireOwner(authentication);
        return ResponseEntity.ok(Map.of("sessions", securityService.listSessions(owner, request, true)));
    }

    @DeleteMapping("/sessions/{familyId}")
    public ResponseEntity<?> revokeSession(
            @PathVariable String familyId,
            Authentication authentication,
            HttpServletRequest request) {
        User owner = requireOwner(authentication);
        return securityService.revokeSession(
                owner, familyId, clientIpResolver.resolve(request), request.getHeader("User-Agent"));
    }

    @PostMapping("/sessions/revoke-others")
    public ResponseEntity<?> revokeOtherSessions(Authentication authentication, HttpServletRequest request) {
        User owner = requireOwner(authentication);
        return securityService.revokeOtherSessions(
                owner, request, clientIpResolver.resolve(request), request.getHeader("User-Agent"));
    }

    @GetMapping("/login-history")
    public ResponseEntity<?> loginHistory(Authentication authentication) {
        User owner = requireOwner(authentication);
        return ResponseEntity.ok(securityService.loginHistory(owner));
    }

    private User requireOwner(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof UserDetails details)) {
            throw new AccessDeniedException("Authentication required");
        }
        User user = userRepository.findByUsername(details.getUsername())
                .orElseGet(() -> userRepository.findByEmail(details.getUsername())
                        .orElseThrow(() -> new AccessDeniedException("User not found")));
        if (user.getRole() != User.Role.PLATFORM_OWNER) {
            throw new AccessDeniedException("Platform owner role required");
        }
        return user;
    }
}
