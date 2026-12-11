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
import org.springframework.web.bind.annotation.*;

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

    public record TwoFactorVerifyRequest(@NotBlank String challengeToken, @NotBlank String code) {}
    public record TwoFactorCodeRequest(@NotBlank String code) {}
    public record TwoFactorDisableRequest(@NotBlank String password, @NotBlank String code) {}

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
        String accessToken = jwtUtil.generateToken(user);
        RefreshTokenService.IssuedToken refresh = refreshTokenService.issueNewFamily(
                user, ip, request.getHeader("User-Agent"));
        authCookieService.addAccessCookie(response, accessToken);
        authCookieService.addRefreshCookie(response, refresh.rawToken());
        return ResponseEntity.ok(new LoginResponse(accessToken, user.getId(), user.getUsername(),
                user.getFullName(), user.getEmail(), user.getRole().name()));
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
                "requiredForAdmin", twoFactorService.isRequiredForAdmin(user)));
    }

    @PostMapping("/2fa/disable")
    public ResponseEntity<?> disableTwoFactor(@Valid @RequestBody TwoFactorDisableRequest body,
                                              Authentication authentication, HttpServletRequest request) {
        User user = authenticatedUser(authentication);
        if (twoFactorService.isRequiredForAdmin(user)) {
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
