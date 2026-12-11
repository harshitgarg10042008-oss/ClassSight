package com.classsight.service;

import com.classsight.entity.AuthEvent;
import com.classsight.entity.PasswordResetToken;
import com.classsight.entity.User;
import com.classsight.repository.PasswordResetTokenRepository;
import com.classsight.repository.UserRepository;
import com.classsight.security.PasswordPolicy;
import com.classsight.security.PasswordUpgradeService;
import com.classsight.security.SecureTokens;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

/**
 * Password reset: 60-minute single-use tokens. forgot-password is enumeration-safe
 * (always 202 from the controller); reset revokes ALL refresh-token families and
 * clears lockout state.
 */
@Service
public class PasswordResetService {

    private static final java.time.Duration RESET_TTL = java.time.Duration.ofMinutes(60);

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final EmailOutboxService emailOutboxService;
    private final AuthEventService authEventService;
    private final RefreshTokenService refreshTokenService;
    private final PasswordUpgradeService passwordUpgradeService;
    private final Clock clock;

    public PasswordResetService(
            UserRepository userRepository,
            PasswordResetTokenRepository tokenRepository,
            EmailOutboxService emailOutboxService,
            AuthEventService authEventService,
            RefreshTokenService refreshTokenService,
            PasswordUpgradeService passwordUpgradeService,
            Clock clock) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.emailOutboxService = emailOutboxService;
        this.authEventService = authEventService;
        this.refreshTokenService = refreshTokenService;
        this.passwordUpgradeService = passwordUpgradeService;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * Creates a reset token and queues the email when the user exists.
     * Caller (controller) always returns the same 202 regardless.
     */
    @Transactional
    public void requestReset(String email, String ip, String userAgent) {
        if (email == null || email.isBlank()) {
            return;
        }
        String normalized = email.trim().toLowerCase(java.util.Locale.ROOT);
        Optional<User> userOpt = userRepository.findByEmail(normalized);
        if (userOpt.isEmpty()) {
            return;
        }
        User user = userOpt.get();

        LocalDateTime now = nowUtc();
        tokenRepository.invalidateUnusedForUser(user.getId(), now);

        String rawToken = SecureTokens.generate();
        PasswordResetToken token = new PasswordResetToken();
        token.setUserId(user.getId());
        token.setTenantId(user.getTenantId());
        token.setTokenHash(SecureTokens.hash(rawToken));
        token.setExpiresAt(now.plus(RESET_TTL));
        token.setUsedAt(null);
        token.setCreatedAt(now);
        tokenRepository.save(token);

        emailOutboxService.enqueue(user.getTenantId(), user.getEmail(), "password-reset",
                Map.of(
                        "name", user.getFullName() == null ? "" : user.getFullName(),
                        "actionPath", "/reset-password?token="
                ),
                rawToken);

        authEventService.record(user.getTenantId(), user.getId(), user.getUsername(),
                AuthEvent.EventType.PASSWORD_RESET_REQUESTED, ip, userAgent);
    }

    /**
     * @return the affected user on success; throws IllegalArgumentException for any
     *         invalid/expired/used token or policy violation (generic 400 upstream).
     */
    @Transactional
    public User resetPassword(String rawToken, String newPassword, String ip, String userAgent) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalArgumentException("INVALID_TOKEN");
        }
        LocalDateTime now = nowUtc();
        Optional<PasswordResetToken> found = tokenRepository.findByTokenHash(SecureTokens.hash(rawToken));
        if (found.isEmpty()) {
            throw new IllegalArgumentException("INVALID_TOKEN");
        }
        PasswordResetToken token = found.get();
        if (token.getUsedAt() != null || token.getExpiresAt() == null || !token.getExpiresAt().isAfter(now)) {
            throw new IllegalArgumentException("INVALID_TOKEN");
        }

        Optional<User> userOpt = userRepository.findById(token.getUserId());
        if (userOpt.isEmpty()) {
            throw new IllegalArgumentException("INVALID_TOKEN");
        }
        User user = userOpt.get();

        String violation = PasswordPolicy.violation(newPassword, user.getEmail(), user.getUsername());
        if (violation != null) {
            throw new IllegalArgumentException("Password does not meet the policy (" + violation + ")");
        }

        int claimed = tokenRepository.markUsedIfUnused(token.getId(), now);
        if (claimed == 0) {
            throw new IllegalArgumentException("INVALID_TOKEN");
        }

        user.setPassword(passwordUpgradeService.encodeStrong(newPassword));
        user.setFailedLoginCount(0);
        user.setLastFailedLoginAt(null);
        user.setLockedUntil(null);
        userRepository.save(user);

        // Revoke every refresh-token family so old sessions die with the old password.
        refreshTokenService.revokeAllForUser(user, ip, userAgent);

        authEventService.record(user.getTenantId(), user.getId(), user.getUsername(),
                AuthEvent.EventType.PASSWORD_RESET_DONE, ip, userAgent);

        emailOutboxService.enqueue(user.getTenantId(), user.getEmail(), "password-changed",
                Map.of(
                        "name", user.getFullName() == null ? "" : user.getFullName(),
                        "actionPath", "/login"
                ),
                null);

        return user;
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
