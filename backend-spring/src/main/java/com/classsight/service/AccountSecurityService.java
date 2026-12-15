package com.classsight.service;

import com.classsight.dto.LoginResponse;
import com.classsight.entity.AuthEvent;
import com.classsight.entity.RefreshToken;
import com.classsight.entity.User;
import com.classsight.repository.AuthEventRepository;
import com.classsight.repository.UserRepository;
import com.classsight.security.AuthCookieService;
import com.classsight.security.AuthRateLimiter;
import com.classsight.security.JwtUtil;
import com.classsight.security.PasswordPolicy;
import com.classsight.security.PasswordUpgradeService;
import com.classsight.security.TwoFactorRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Shared account security operations (password change, TOTP recovery/re-enrol,
 * active sessions, login history with masked IP) used by both /auth/** and
 * /api/owner/settings/**.
 */
@Service
public class AccountSecurityService {

    private final UserRepository userRepository;
    private final AuthEventRepository authEventRepository;
    private final RefreshTokenService refreshTokenService;
    private final TwoFactorService twoFactorService;
    private final TwoFactorRateLimiter twoFactorRateLimiter;
    private final PasswordUpgradeService passwordUpgradeService;
    private final AuditLogService auditLogService;
    private final AuthCookieService authCookieService;
    private final JwtUtil jwtUtil;

    public AccountSecurityService(
            UserRepository userRepository,
            AuthEventRepository authEventRepository,
            RefreshTokenService refreshTokenService,
            TwoFactorService twoFactorService,
            TwoFactorRateLimiter twoFactorRateLimiter,
            PasswordUpgradeService passwordUpgradeService,
            AuditLogService auditLogService,
            AuthCookieService authCookieService,
            JwtUtil jwtUtil) {
        this.userRepository = userRepository;
        this.authEventRepository = authEventRepository;
        this.refreshTokenService = refreshTokenService;
        this.twoFactorService = twoFactorService;
        this.twoFactorRateLimiter = twoFactorRateLimiter;
        this.passwordUpgradeService = passwordUpgradeService;
        this.auditLogService = auditLogService;
        this.authCookieService = authCookieService;
        this.jwtUtil = jwtUtil;
    }

    public static String maskIp(String ip) {
        if (ip == null || ip.isBlank()) {
            return "—";
        }
        String trimmed = ip.trim();
        if (trimmed.contains(".")) {
            int lastDot = trimmed.lastIndexOf('.');
            if (lastDot > 0) {
                return trimmed.substring(0, lastDot) + ".***";
            }
        }
        if (trimmed.contains(":")) {
            if ("::1".equals(trimmed) || trimmed.startsWith("0:0:0:0:0:0:0:")) {
                return "::***";
            }
            int firstColon = trimmed.indexOf(':');
            int secondColon = firstColon >= 0 ? trimmed.indexOf(':', firstColon + 1) : -1;
            if (secondColon > 0) {
                return trimmed.substring(0, secondColon) + ":****";
            }
            return "****";
        }
        return "***";
    }

    public ResponseEntity<?> changePassword(
            User user,
            String currentPassword,
            String newPassword,
            String ip,
            String userAgent,
            HttpServletResponse response) {
        AuthRateLimiter.RateLimitResult limit = twoFactorRateLimiter.check(ip, "pw:" + user.getId());
        if (!limit.allowed()) {
            return rateLimited(limit);
        }
        if (!passwordUpgradeService.matches(currentPassword, user.getPassword())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "code", "INVALID_CURRENT_PASSWORD",
                    "message", "Current password was not accepted."));
        }
        String violation = PasswordPolicy.violation(newPassword, user.getEmail(), user.getUsername());
        if (violation != null) {
            return ResponseEntity.badRequest().body(Map.of(
                    "code", violation,
                    "message", "New password does not meet policy requirements."));
        }
        if (passwordUpgradeService.matches(newPassword, user.getPassword())) {
            return ResponseEntity.badRequest().body(Map.of(
                    "code", "SAME_AS_CURRENT",
                    "message", "New password must differ from current password."));
        }
        user.setPassword(passwordUpgradeService.encodeStrong(newPassword));
        user.setMustChangePassword(false);
        userRepository.save(user);
        refreshTokenService.revokeAllForUser(user, ip, userAgent);
        auditLogService.record(user.getTenantId(), user.getId(), "PASSWORD_CHANGED", "User",
                user.getId(), Map.of("via", "self_service"), ip);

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

    public ResponseEntity<?> regenerateRecoveryCodes(User user, String password, String code, String ip) {
        AuthRateLimiter.RateLimitResult limit = twoFactorRateLimiter.check(ip, "regen:" + user.getId());
        if (!limit.allowed()) {
            return rateLimited(limit);
        }
        try {
            List<String> codes = twoFactorService.regenerateRecoveryCodes(user, password, code);
            auditLogService.record(user.getTenantId(), user.getId(), "RECOVERY_CODES_REGENERATED", "User",
                    user.getId(), Map.of("count", codes.size()), ip);
            return ResponseEntity.ok(Map.of("recoveryCodes", codes));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    public ResponseEntity<?> startReEnrollment(User user, String password, String code, String ip) {
        AuthRateLimiter.RateLimitResult limit = twoFactorRateLimiter.check(ip, "reenroll:" + user.getId());
        if (!limit.allowed()) {
            return rateLimited(limit);
        }
        try {
            TwoFactorService.Enrollment enrollment = twoFactorService.startReEnrollment(user, password, code);
            auditLogService.record(user.getTenantId(), user.getId(), "TOTP_REENROLL_STARTED", "User",
                    user.getId(), Map.of("userId", user.getId()), ip);
            return ResponseEntity.ok(Map.of("secret", enrollment.secret(), "otpauthUri", enrollment.otpauthUri()));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    public ResponseEntity<?> confirmReEnrollment(User user, String code, String ip) {
        AuthRateLimiter.RateLimitResult limit = twoFactorRateLimiter.check(ip, "reenroll_confirm:" + user.getId());
        if (!limit.allowed()) {
            return rateLimited(limit);
        }
        try {
            List<String> codes = twoFactorService.confirmReEnrollment(user, code);
            auditLogService.record(user.getTenantId(), user.getId(), "TOTP_REENROLLED", "User",
                    user.getId(), Map.of("userId", user.getId()), ip);
            return ResponseEntity.ok(Map.of("status", "enabled", "recoveryCodes", codes));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    public List<Map<String, Object>> listSessions(User user, HttpServletRequest request, boolean maskIps) {
        String currentHash = Optional.ofNullable(authCookieService.extractRefreshCookie(request))
                .filter(s -> !s.isBlank())
                .map(RefreshTokenService::sha256Hex)
                .orElse(null);
        Map<UUID, RefreshToken> latest = new LinkedHashMap<>();
        for (RefreshToken t : refreshTokenService.activeTokensForUser(user)) {
            latest.merge(t.getFamilyId(), t, (a, b) -> a.getIssuedAt().isAfter(b.getIssuedAt()) ? a : b);
        }
        return latest.values().stream()
                .sorted((a, b) -> b.getIssuedAt().compareTo(a.getIssuedAt()))
                .map(t -> Map.<String, Object>of(
                        "familyId", t.getFamilyId().toString(),
                        "userAgent", t.getUserAgent() == null ? "" : t.getUserAgent(),
                        "ip", maskIps ? maskIp(t.getIp()) : (t.getIp() == null ? "" : t.getIp()),
                        "issuedAt", t.getIssuedAt().toString(),
                        "expiresAt", t.getExpiresAt().toString(),
                        "current", currentHash != null && currentHash.equals(t.getTokenHash())))
                .toList();
    }

    public ResponseEntity<?> revokeSession(User user, String familyId, String ip, String userAgent) {
        UUID fid;
        try {
            fid = UUID.fromString(familyId);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", "Invalid session id"));
        }
        boolean revoked = refreshTokenService.revokeFamilyForUser(user, fid, ip, userAgent);
        if (!revoked) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", "Session not found"));
        }
        auditLogService.record(user.getTenantId(), user.getId(), "SESSION_REVOKED", "User",
                user.getId(), Map.of("familyId", fid.toString()), ip);
        return ResponseEntity.ok(Map.of("status", "revoked"));
    }

    public ResponseEntity<?> revokeOtherSessions(User user, HttpServletRequest request, String ip, String userAgent) {
        String rawRefresh = authCookieService.extractRefreshCookie(request);
        UUID currentFamily = refreshTokenService.findFamilyIdByRawToken(rawRefresh).orElse(null);
        int count = refreshTokenService.revokeOtherFamiliesForUser(user, currentFamily, ip, userAgent);
        auditLogService.record(user.getTenantId(), user.getId(), "SESSIONS_REVOKED_OTHERS", "User",
                user.getId(), Map.of("revokedTokens", count), ip);
        return ResponseEntity.ok(Map.of("status", "revoked_others", "revokedCount", count));
    }

    public Map<String, Object> loginHistory(User user) {
        List<AuthEvent> events = authEventRepository
                .findTop20ByUserIdAndTypeOrderByCreatedAtDesc(user.getId(), AuthEvent.EventType.LOGIN_OK);
        long failedAttempts = authEventRepository.countFailedLoginsForUser(
                user.getId(), user.getUsername(), user.getEmail());
        List<Map<String, Object>> items = events.stream()
                .map(e -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", e.getId());
                    row.put("type", e.getType().name());
                    row.put("createdAt", e.getCreatedAt() == null ? null : e.getCreatedAt().toString());
                    row.put("userAgent", e.getUserAgent() == null ? "" : e.getUserAgent());
                    row.put("maskedIp", maskIp(e.getIp()));
                    return row;
                })
                .toList();
        return Map.of("items", items, "failedAttempts", failedAttempts);
    }

    private static ResponseEntity<?> rateLimited(AuthRateLimiter.RateLimitResult limit) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(limit.retryAfterSeconds()))
                .body(Map.of("code", "RATE_LIMITED", "message", "Too many requests. Please try again later."));
    }
}
