package com.classsight.controller;

import com.classsight.entity.Tenant;
import com.classsight.repository.TenantRepository;
import com.classsight.security.AuthRateLimiter;
import com.classsight.security.ClientIpResolver;
import com.classsight.service.EmailVerificationService;
import com.classsight.service.InviteService;
import com.classsight.service.JoinRequestService;
import com.classsight.service.PasswordResetService;
import com.classsight.service.SignupService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * B1c public self-service auth endpoints. All are permitAll in SecurityConfig,
 * rate-limited here, and designed to be enumeration-safe (generic bodies).
 */
@RestController
@RequestMapping("/auth")
public class AuthAccountController {

    public record SignupRequest(
            @NotBlank String institutionName,
            @NotBlank String adminName,
            @NotBlank String email,
            @NotBlank String password,
            String institutionType,
            String city,
            String state) {}

    public record TokenRequest(@NotBlank String token) {}

    public record EmailRequest(@NotBlank String email) {}

    public record ResetPasswordRequest(@NotBlank String token, @NotBlank String newPassword) {}

    public record AcceptInviteRequest(
            @NotBlank String token,
            @NotBlank String name,
            String username,
            @NotBlank String password) {}

    public record JoinRequestBody(
            @NotBlank String slug,
            @NotBlank String name,
            @NotBlank String email,
            @NotBlank String requestedRole) {}

    private final SignupService signupService;
    private final EmailVerificationService emailVerificationService;
    private final PasswordResetService passwordResetService;
    private final InviteService inviteService;
    private final JoinRequestService joinRequestService;
    private final TenantRepository tenantRepository;
    private final AuthRateLimiter authRateLimiter;
    private final ClientIpResolver clientIpResolver;

    public AuthAccountController(
            SignupService signupService,
            EmailVerificationService emailVerificationService,
            PasswordResetService passwordResetService,
            InviteService inviteService,
            JoinRequestService joinRequestService,
            TenantRepository tenantRepository,
            AuthRateLimiter authRateLimiter,
            ClientIpResolver clientIpResolver) {
        this.signupService = signupService;
        this.emailVerificationService = emailVerificationService;
        this.passwordResetService = passwordResetService;
        this.inviteService = inviteService;
        this.joinRequestService = joinRequestService;
        this.tenantRepository = tenantRepository;
        this.authRateLimiter = authRateLimiter;
        this.clientIpResolver = clientIpResolver;
    }

    @PostMapping("/signup")
    public ResponseEntity<?> signup(@Valid @RequestBody SignupRequest body, HttpServletRequest request) {
        String ip = clientIpResolver.resolve(request);
        AuthRateLimiter.RateLimitResult limit = authRateLimiter.checkSignup(ip, body.email());
        if (!limit.allowed()) {
            return rateLimited(limit);
        }
        // Always 201 {"status":"accepted"} for success AND duplicates (no enumeration).
        // Password-policy violations surface as 400 — they reveal nothing about accounts.
        signupService.signup(body.institutionName(), body.adminName(), body.email(),
                body.password(), ip, request.getHeader("User-Agent"),
                body.institutionType(), body.city(), body.state());
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("status", "accepted"));
    }

    @PostMapping("/verify-email")
    public ResponseEntity<?> verifyEmail(@Valid @RequestBody TokenRequest body, HttpServletRequest request) {
        boolean ok = emailVerificationService.verify(body.token(),
                clientIpResolver.resolve(request), request.getHeader("User-Agent"));
        if (!ok) {
            return invalidToken();
        }
        return ResponseEntity.ok(Map.of("status", "verified"));
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<?> resendVerification(@Valid @RequestBody EmailRequest body, HttpServletRequest request) {
        String ip = clientIpResolver.resolve(request);
        AuthRateLimiter.RateLimitResult limit = authRateLimiter.checkResendVerification(ip, body.email());
        if (!limit.allowed()) {
            return rateLimited(limit);
        }
        emailVerificationService.resend(body.email(), ip, request.getHeader("User-Agent"));
        return ResponseEntity.accepted().body(Map.of("status", "accepted"));
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<?> forgotPassword(@Valid @RequestBody EmailRequest body, HttpServletRequest request) {
        String ip = clientIpResolver.resolve(request);
        AuthRateLimiter.RateLimitResult limit = authRateLimiter.checkPasswordReset(ip, body.email());
        if (!limit.allowed()) {
            return rateLimited(limit);
        }
        // Always identical 202 — unknown addresses take the same code path minus the email.
        passwordResetService.requestReset(body.email(), ip, request.getHeader("User-Agent"));
        return ResponseEntity.accepted().body(Map.of("status", "accepted"));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<?> resetPassword(@Valid @RequestBody ResetPasswordRequest body, HttpServletRequest request) {
        passwordResetService.resetPassword(body.token(), body.newPassword(),
                clientIpResolver.resolve(request), request.getHeader("User-Agent"));
        return ResponseEntity.ok(Map.of("status", "updated"));
    }

    @PostMapping("/accept-invite")
    public ResponseEntity<?> acceptInvite(@Valid @RequestBody AcceptInviteRequest body, HttpServletRequest request) {
        String username = inviteService.acceptInvite(body.token(), body.name(), body.username(),
                body.password(), clientIpResolver.resolve(request), request.getHeader("User-Agent"));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("status", "created", "username", username));
    }

    @GetMapping("/invite-info")
    public ResponseEntity<?> inviteInfo(@RequestParam("token") String token) {
        InviteService.InviteInfo info = inviteService.inviteInfo(token);
        return ResponseEntity.ok(Map.of(
                "tenantName", info.tenantName(),
                "role", info.role(),
                "emailMasked", info.emailMasked()));
    }

    @GetMapping("/institutions/lookup")
    public ResponseEntity<?> lookupInstitution(@RequestParam("slug") String slug) {
        Tenant tenant = tenantRepository.findBySlug(slug == null ? "" : slug.trim().toLowerCase(java.util.Locale.ROOT))
                .filter(t -> t.getStatus() == Tenant.TenantStatus.ACTIVE)
                .orElseThrow(() -> new com.classsight.exception.ResourceNotFoundException("Institution not found"));
        return ResponseEntity.ok(Map.of("name", tenant.getName(), "slug", tenant.getSlug()));
    }

    @PostMapping("/join-request")
    public ResponseEntity<?> joinRequest(@Valid @RequestBody JoinRequestBody body, HttpServletRequest request) {
        String ip = clientIpResolver.resolve(request);
        AuthRateLimiter.RateLimitResult limit = authRateLimiter.checkJoinRequest(ip, body.email());
        if (!limit.allowed()) {
            return rateLimited(limit);
        }
        joinRequestService.submit(body.slug(), body.name(), body.email(), body.requestedRole(),
                ip, request.getHeader("User-Agent"));
        return ResponseEntity.accepted().body(Map.of("status", "received"));
    }

    private ResponseEntity<?> rateLimited(AuthRateLimiter.RateLimitResult limit) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(limit.retryAfterSeconds()))
                .body(Map.of(
                        "status", "error",
                        "code", "RATE_LIMITED",
                        "message", "Too many requests. Please try again later."));
    }

    private ResponseEntity<?> invalidToken() {
        return ResponseEntity.badRequest().body(Map.of(
                "status", "error",
                "code", "INVALID_TOKEN",
                "message", "This link is invalid or has expired"));
    }
}
