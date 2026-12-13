package com.classsight.controller;

import com.classsight.dto.LoginRequest;
import com.classsight.dto.LoginResponse;
import com.classsight.dto.UserResponse;
import com.classsight.entity.AuthEvent;
import com.classsight.entity.RefreshToken;
import com.classsight.entity.Tenant;
import com.classsight.entity.User;
import com.classsight.repository.TenantRepository;
import com.classsight.repository.UserRepository;
import com.classsight.security.AuthCookieService;
import com.classsight.security.AuthRateLimiter;
import com.classsight.security.ClientIpResolver;
import com.classsight.security.JwtUtil;
import com.classsight.security.PasswordPolicy;
import com.classsight.security.PasswordUpgradeService;
import com.classsight.service.AuthEventService;
import com.classsight.service.AuthService;
import com.classsight.service.RefreshTokenService;
import com.classsight.service.TwoFactorService;
import com.classsight.service.AuditLogService;
import com.classsight.security.TwoFactorRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import io.jsonwebtoken.Claims;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private static final String GENERIC_LOGIN_ERROR = "Invalid username or password";

    @Autowired
    private AuthService authService;

    @Autowired
    private AuthRateLimiter authRateLimiter;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private AuthCookieService authCookieService;

    @Autowired
    private RefreshTokenService refreshTokenService;

    @Autowired
    private AuthEventService authEventService;

    @Autowired
    private ClientIpResolver clientIpResolver;

    @Autowired
    private TwoFactorService twoFactorService;

    @Autowired
    private TwoFactorRateLimiter twoFactorRateLimiter;

    @Autowired
    private AuditLogService auditLogService;

    @Autowired
    private PasswordUpgradeService passwordUpgradeService;

    public record TwoFactorVerifyRequest(@NotBlank String challengeToken, @NotBlank String code) {}
    public record TwoFactorCodeRequest(@NotBlank String code) {}
    public record TwoFactorDisableRequest(@NotBlank String password, @NotBlank String code) {}
    public record PasswordChangeRequest(@NotBlank String challengeToken,
                                        @NotBlank String currentPassword,
                                        @NotBlank String newPassword) {}
    public record SessionPasswordChangeRequest(@NotBlank String currentPassword,
                                               @NotBlank String newPassword) {}
    public record TwoFactorSetupRequest(@NotBlank String challengeToken) {}
    public record TwoFactorSetupConfirmRequest(@NotBlank String challengeToken, @NotBlank String code) {}

    @PostMapping("/login")
    public ResponseEntity<?> login(
            @Valid @RequestBody LoginRequest loginRequest,
            HttpServletRequest request,
            HttpServletResponse response) {
        String ip = clientIpResolver.resolve(request);
        String userAgent = request.getHeader("User-Agent");

        if (authRateLimiter != null) {
            AuthRateLimiter.RateLimitResult limit = authRateLimiter.checkLogin(ip, loginRequest.getUsernameOrEmail());
            if (!limit.allowed()) {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .header(HttpHeaders.RETRY_AFTER, String.valueOf(limit.retryAfterSeconds()))
                        .body(Map.of(
                                "status", "error",
                                "code", "RATE_LIMITED",
                                "message", "Too many login attempts. Please try again later."
                        ));
            }
        }

        AuthService.LoginOutcome outcome = authService.authenticate(
                loginRequest.getUsernameOrEmail(),
                loginRequest.getPassword(),
                ip,
                userAgent
        );

        if (outcome instanceof AuthService.LoginOutcome.TwoFactorRequired challenge) {
            return ResponseEntity.ok(Map.of("status", "2FA_REQUIRED", "challengeToken", challenge.challengeToken()));
        }

        if (outcome instanceof AuthService.LoginOutcome.TwoFactorEnrollmentRequired challenge) {
            return ResponseEntity.ok(Map.of("status", "TWO_FACTOR_ENROLL_REQUIRED", "challengeToken", challenge.challengeToken()));
        }

        if (outcome instanceof AuthService.LoginOutcome.PasswordChangeRequired challenge) {
            return ResponseEntity.ok(Map.of("status", "PASSWORD_CHANGE_REQUIRED", "challengeToken", challenge.challengeToken()));
        }

        if (outcome instanceof AuthService.LoginOutcome.Success success) {
            User user = success.user();
            authCookieService.addAccessCookie(response, success.accessToken());
            authCookieService.addRefreshCookie(response, success.rawRefreshToken());
            return ResponseEntity.ok(new LoginResponse(
                    success.accessToken(),
                    user.getId(),
                    user.getUsername(),
                    user.getFullName(),
                    user.getEmail(),
                    user.getRole().name()
            ));
        }

        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(GENERIC_LOGIN_ERROR);
    }

    @PostMapping("/2fa/verify")
    public ResponseEntity<?> verifyTwoFactor(@Valid @RequestBody TwoFactorVerifyRequest body,
                                             HttpServletRequest request, HttpServletResponse response) {
        String ip = clientIpResolver.resolve(request);
        AuthRateLimiter.RateLimitResult limit = twoFactorRateLimiter.check(ip, body.challengeToken());
        if (!limit.allowed()) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, String.valueOf(limit.retryAfterSeconds()))
                    .body(Map.of("code", "RATE_LIMITED"));
        }
        Optional<User> verified;
        try {
            verified = twoFactorService.verifyLogin(body.challengeToken(), body.code(), ip, request.getHeader("User-Agent"));
        } catch (IllegalArgumentException locked) {
            verified = Optional.empty();
        }
        if (verified.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("message", "Invalid or expired challenge"));
        }
        User user = verified.get();
        if (Boolean.TRUE.equals(user.getMustChangePassword())) {
            String challenge = jwtUtil.generateChallengeToken(user, "pwd_change", Duration.ofMinutes(10));
            return ResponseEntity.ok(Map.of("status", "PASSWORD_CHANGE_REQUIRED", "challengeToken", challenge));
        }
        return issueSession(user, ip, request.getHeader("User-Agent"), response);
    }

    /** Completes a forced password change using the short-lived login challenge token. */
    @PostMapping("/password-change/complete")
    public ResponseEntity<?> completePasswordChange(@Valid @RequestBody PasswordChangeRequest body,
                                                    HttpServletRequest request, HttpServletResponse response) {
        String ip = clientIpResolver.resolve(request);
        String userAgent = request.getHeader("User-Agent");
        Claims claims = jwtUtil.parseClaimsSafe(body.challengeToken());
        if (claims == null || !"pwd_change".equals(claims.get("purpose"))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(GENERIC_LOGIN_ERROR);
        }
        User user = userRepository.findByUsername(claims.getSubject()).orElse(null);
        if (user == null || !Boolean.TRUE.equals(user.getMustChangePassword())
                || !passwordUpgradeService.matches(body.currentPassword(), user.getPassword())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(GENERIC_LOGIN_ERROR);
        }
        String violation = PasswordPolicy.violation(body.newPassword(), user.getEmail(), user.getUsername());
        if (violation != null) {
            return ResponseEntity.badRequest().body(Map.of("code", violation));
        }
        if (passwordUpgradeService.matches(body.newPassword(), user.getPassword())) {
            return ResponseEntity.badRequest().body(Map.of("code", "SAME_AS_CURRENT"));
        }
        user.setPassword(passwordUpgradeService.encodeStrong(body.newPassword()));
        user.setMustChangePassword(false);
        userRepository.save(user);
        refreshTokenService.revokeAllForUser(user, ip, userAgent);
        auditLogService.record(user.getTenantId(), user.getId(), "PASSWORD_CHANGED", "User",
                user.getId(), Map.of("via", "forced_change"), ip);
        return issueSession(user, ip, userAgent, response);
    }

    /** Authenticated password change for a signed-in user. */
    @PostMapping("/change-password")
    public ResponseEntity<?> changePassword(@Valid @RequestBody SessionPasswordChangeRequest body,
                                            Authentication authentication,
                                            HttpServletRequest request, HttpServletResponse response) {
        String ip = clientIpResolver.resolve(request);
        String userAgent = request.getHeader("User-Agent");
        User user = userRepository.findByUsername(authentication.getName()).orElse(null);
        if (user == null || !passwordUpgradeService.matches(body.currentPassword(), user.getPassword())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("code", "INVALID_CURRENT_PASSWORD"));
        }
        String violation = PasswordPolicy.violation(body.newPassword(), user.getEmail(), user.getUsername());
        if (violation != null) {
            return ResponseEntity.badRequest().body(Map.of("code", violation));
        }
        if (passwordUpgradeService.matches(body.newPassword(), user.getPassword())) {
            return ResponseEntity.badRequest().body(Map.of("code", "SAME_AS_CURRENT"));
        }
        user.setPassword(passwordUpgradeService.encodeStrong(body.newPassword()));
        user.setMustChangePassword(false);
        userRepository.save(user);
        refreshTokenService.revokeAllForUser(user, ip, userAgent);
        auditLogService.record(user.getTenantId(), user.getId(), "PASSWORD_CHANGED", "User",
                user.getId(), Map.of("via", "self_service"), ip);
        return issueSession(user, ip, userAgent, response);
    }

    /** Starts TOTP enrollment for a PLATFORM_OWNER who must set up 2FA before first access. */
    @PostMapping("/2fa/setup")
    public ResponseEntity<?> startTwoFactorSetup(@Valid @RequestBody TwoFactorSetupRequest body) {
        Optional<User> userOpt = twoFactorService.userForLoginChallenge(body.challengeToken());
        if (userOpt.isEmpty() || userOpt.get().getRole() != User.Role.PLATFORM_OWNER) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(GENERIC_LOGIN_ERROR);
        }
        TwoFactorService.Enrollment enrollment = twoFactorService.startEnrollment(userOpt.get());
        return ResponseEntity.ok(Map.of("secret", enrollment.secret(), "otpauthUri", enrollment.otpauthUri()));
    }

    /** Confirms TOTP enrollment and completes sign-in for the PLATFORM_OWNER. */
    @PostMapping("/2fa/setup-confirm")
    public ResponseEntity<?> confirmTwoFactorSetup(@Valid @RequestBody TwoFactorSetupConfirmRequest body,
                                                   HttpServletRequest request, HttpServletResponse response) {
        String ip = clientIpResolver.resolve(request);
        String userAgent = request.getHeader("User-Agent");
        Optional<User> userOpt = twoFactorService.userForLoginChallenge(body.challengeToken());
        if (userOpt.isEmpty() || userOpt.get().getRole() != User.Role.PLATFORM_OWNER) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(GENERIC_LOGIN_ERROR);
        }
        User user = userOpt.get();
        List<String> recoveryCodes;
        try {
            recoveryCodes = twoFactorService.confirmEnrollment(user, body.code());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("message", "Invalid or expired challenge"));
        }
        twoFactorService.consumeLoginChallenge(body.challengeToken());
        authEventService.record(user.getTenantId(), user.getId(), user.getUsername(),
                AuthEvent.EventType.LOGIN_OK, ip, userAgent);
        ResponseEntity<LoginResponse> session = issueSession(user, ip, userAgent, response);
        LoginResponse login = session.getBody();
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        if (login != null) {
            payload.put("token", login.getToken());
            payload.put("userId", login.getUserId());
            payload.put("username", login.getUsername());
            payload.put("fullName", login.getFullName());
            payload.put("email", login.getEmail());
            payload.put("role", login.getRole());
        }
        payload.put("recoveryCodes", recoveryCodes);
        return ResponseEntity.ok(payload);
    }

    private ResponseEntity<LoginResponse> issueSession(User user, String ip, String userAgent,
                                                       HttpServletResponse response) {
        String accessToken = jwtUtil.generateToken(user);
        RefreshTokenService.IssuedToken refresh = refreshTokenService.issueNewFamily(user, ip, userAgent);
        authCookieService.addAccessCookie(response, accessToken);
        authCookieService.addRefreshCookie(response, refresh.rawToken());
        return ResponseEntity.ok(new LoginResponse(
                accessToken,
                user.getId(),
                user.getUsername(),
                user.getFullName(),
                user.getEmail(),
                user.getRole().name()
        ));
    }

    @PostMapping("/2fa/enroll")
    public ResponseEntity<?> startTwoFactorEnrollment(Authentication authentication, HttpServletRequest request) {
        User user = authenticatedUser(authentication);
        AuthRateLimiter.RateLimitResult limit = twoFactorRateLimiter.check(
                clientIpResolver.resolve(request), "enroll:" + user.getId());
        if (!limit.allowed()) return ResponseEntity.status(429).header(HttpHeaders.RETRY_AFTER,
                String.valueOf(limit.retryAfterSeconds())).body(Map.of("code", "RATE_LIMITED"));
        TwoFactorService.Enrollment enrollment = twoFactorService.startEnrollment(user);
        return ResponseEntity.ok(Map.of("secret", enrollment.secret(), "otpauthUri", enrollment.otpauthUri()));
    }

    @PostMapping("/2fa/confirm")
    public ResponseEntity<?> confirmTwoFactorEnrollment(@Valid @RequestBody TwoFactorCodeRequest body,
                                                        Authentication authentication, HttpServletRequest request) {
        User user = authenticatedUser(authentication);
        AuthRateLimiter.RateLimitResult limit = twoFactorRateLimiter.check(
                clientIpResolver.resolve(request), "confirm:" + user.getId());
        if (!limit.allowed()) return ResponseEntity.status(429).header(HttpHeaders.RETRY_AFTER,
                String.valueOf(limit.retryAfterSeconds())).body(Map.of("code", "RATE_LIMITED"));
        var codes = twoFactorService.confirmEnrollment(user, body.code());
        auditLogService.record(user.getTenantId(), user.getId(), "TOTP_ENROLLED", "user", user.getId(),
                Map.of("userId", user.getId()), clientIpResolver.resolve(request));
        return ResponseEntity.ok(Map.of("status", "enabled", "recoveryCodes", codes));
    }

    @GetMapping("/2fa/status")
    public ResponseEntity<?> twoFactorStatus(Authentication authentication) {
        User user = authenticatedUser(authentication);
        return ResponseEntity.ok(Map.of(
                "enabled", twoFactorService.isEnabled(user),
                "required", twoFactorService.isRequired(user),
                "requiredForAdmin", twoFactorService.isRequiredForAdmin(user)));
    }

    @PostMapping("/2fa/disable")
    public ResponseEntity<?> disableTwoFactor(@Valid @RequestBody TwoFactorDisableRequest body,
                                              Authentication authentication, HttpServletRequest request) {
        User user = authenticatedUser(authentication);
        if (twoFactorService.isRequired(user)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                    "code", "TWO_FACTOR_REQUIRED_BY_POLICY",
                    "message", "Your institution requires two-factor authentication for administrator accounts"));
        }
        AuthRateLimiter.RateLimitResult limit = twoFactorRateLimiter.check(
                clientIpResolver.resolve(request), "disable:" + user.getId());
        if (!limit.allowed()) return ResponseEntity.status(429).header(HttpHeaders.RETRY_AFTER,
                String.valueOf(limit.retryAfterSeconds())).body(Map.of("code", "RATE_LIMITED"));
        if (!twoFactorService.disable(user, body.password(), body.code())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Password or code was not accepted"));
        }
        auditLogService.record(user.getTenantId(), user.getId(), "TOTP_DISABLED", "user", user.getId(),
                Map.of("userId", user.getId()), clientIpResolver.resolve(request));
        return ResponseEntity.ok(Map.of("status", "disabled"));
    }

    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(HttpServletRequest request, HttpServletResponse response) {
        String ip = clientIpResolver.resolve(request);
        if (authRateLimiter != null) {
            AuthRateLimiter.RateLimitResult limit = authRateLimiter.checkRefresh(ip);
            if (!limit.allowed()) {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .header(HttpHeaders.RETRY_AFTER, String.valueOf(limit.retryAfterSeconds()))
                        .body(Map.of(
                                "status", "error",
                                "code", "RATE_LIMITED",
                                "message", "Too many refresh requests. Please try again later."
                        ));
            }
        }

        String rawRefresh = authCookieService.extractRefreshCookie(request);
        String userAgent = request.getHeader("User-Agent");

        RefreshTokenService.RotationResult result = refreshTokenService.rotate(rawRefresh, ip, userAgent);
        if (result instanceof RefreshTokenService.RotationResult.Rotated rotated) {
            User user = rotated.user();
            String accessToken = jwtUtil.generateToken(user);
            authCookieService.addAccessCookie(response, accessToken);
            authCookieService.addRefreshCookie(response, rotated.rawToken());
            return ResponseEntity.ok(new LoginResponse(
                    accessToken,
                    user.getId(),
                    user.getUsername(),
                    user.getFullName(),
                    user.getEmail(),
                    user.getRole().name()
            ));
        }
        if (result instanceof RefreshTokenService.RotationResult.RaceConflict) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("code", "REFRESH_RACE", "message", "Refresh already in progress"));
        }

        authCookieService.clearAuthCookies(response);
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("code", "REFRESH_INVALID", "message", "Session expired. Please log in again."));
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logoutPost(
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {
        return performLogout(authentication, request, response);
    }

    @GetMapping("/logout")
    public ResponseEntity<?> logoutGet(
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {
        return performLogout(authentication, request, response);
    }

    @PostMapping("/logout-all")
    public ResponseEntity<?> logoutAll(
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {
        if (authentication == null || !(authentication.getPrincipal() instanceof UserDetails userDetails)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Unauthorized"));
        }
        User user = findUser(userDetails.getUsername());
        String ip = clientIpResolver.resolve(request);
        String userAgent = request.getHeader("User-Agent");
        refreshTokenService.revokeAllForUser(user, ip, userAgent);
        authCookieService.clearAuthCookies(response);
        return ResponseEntity.ok(Map.of("status", "logged_out_all"));
    }

    /** Active sign-in sessions (refresh-token families) for the current user. */
    @GetMapping("/sessions")
    public ResponseEntity<?> listSessions(Authentication authentication, HttpServletRequest request) {
        User user = authenticatedUser(authentication);
        String currentHash = Optional.ofNullable(authCookieService.extractRefreshCookie(request))
                .filter(s -> !s.isBlank())
                .map(RefreshTokenService::sha256Hex)
                .orElse(null);
        Map<java.util.UUID, RefreshToken> latest = new java.util.LinkedHashMap<>();
        for (RefreshToken t : refreshTokenService.activeTokensForUser(user)) {
            latest.merge(t.getFamilyId(), t, (a, b) -> a.getIssuedAt().isAfter(b.getIssuedAt()) ? a : b);
        }
        List<Map<String, Object>> sessions = latest.values().stream()
                .sorted((a, b) -> b.getIssuedAt().compareTo(a.getIssuedAt()))
                .map(t -> Map.<String, Object>of(
                        "familyId", t.getFamilyId().toString(),
                        "userAgent", t.getUserAgent() == null ? "" : t.getUserAgent(),
                        "ip", t.getIp() == null ? "" : t.getIp(),
                        "issuedAt", t.getIssuedAt().toString(),
                        "expiresAt", t.getExpiresAt().toString(),
                        "current", currentHash != null && currentHash.equals(t.getTokenHash())))
                .toList();
        return ResponseEntity.ok(Map.of("sessions", sessions));
    }

    /** Revoke one session (refresh-token family) owned by the current user. */
    @DeleteMapping("/sessions/{familyId}")
    public ResponseEntity<?> revokeSession(@PathVariable String familyId,
                                           Authentication authentication,
                                           HttpServletRequest request) {
        User user = authenticatedUser(authentication);
        java.util.UUID fid;
        try {
            fid = java.util.UUID.fromString(familyId);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", "Invalid session id"));
        }
        boolean revoked = refreshTokenService.revokeFamilyForUser(
                user, fid, clientIpResolver.resolve(request), request.getHeader("User-Agent"));
        if (!revoked) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", "Session not found"));
        }
        return ResponseEntity.ok(Map.of("status", "revoked"));
    }

    @GetMapping("/me")
    public ResponseEntity<?> getCurrentUser(Authentication authentication) {
        UserDetails userDetails = (UserDetails) authentication.getPrincipal();
        User user = findUser(userDetails.getUsername());

        Tenant tenant = user.getTenantId() == null ? null
                : tenantRepository.findById(user.getTenantId()).orElse(null);

        return ResponseEntity.ok(new UserResponse(user, tenant));
    }

    private ResponseEntity<?> performLogout(
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {
        String rawRefresh = authCookieService.extractRefreshCookie(request);
        String ip = clientIpResolver.resolve(request);
        String userAgent = request.getHeader("User-Agent");

        Optional<RefreshToken> revoked = refreshTokenService.revokeFamilyByRawToken(rawRefresh, "LOGOUT");
        if (revoked.isPresent()) {
            RefreshToken token = revoked.get();
            String username = userRepository.findById(token.getUserId()).map(User::getUsername).orElse(null);
            authEventService.record(token.getTenantId(), token.getUserId(), username,
                    AuthEvent.EventType.LOGOUT, ip, userAgent);
        } else if (authentication != null && authentication.getPrincipal() instanceof UserDetails userDetails) {
            userRepository.findByUsername(userDetails.getUsername()).ifPresent(user ->
                    authEventService.record(user.getTenantId(), user.getId(), user.getUsername(),
                            AuthEvent.EventType.LOGOUT, ip, userAgent));
        }

        authCookieService.clearAuthCookies(response);
        return ResponseEntity.ok("Logged out");
    }

    private User findUser(String usernameOrEmail) {
        return userRepository.findByUsername(usernameOrEmail)
                .orElseGet(() -> userRepository.findByEmail(usernameOrEmail)
                        .orElseThrow(() -> new RuntimeException("User not found")));
    }

    private User authenticatedUser(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof UserDetails details)) {
            throw new org.springframework.security.access.AccessDeniedException("Authentication required");
        }
        return findUser(details.getUsername());
    }
}
