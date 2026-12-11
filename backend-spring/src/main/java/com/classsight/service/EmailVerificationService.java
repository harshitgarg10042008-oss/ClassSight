package com.classsight.service;

import com.classsight.entity.AuthEvent;
import com.classsight.entity.EmailVerificationToken;
import com.classsight.entity.User;
import com.classsight.repository.EmailVerificationTokenRepository;
import com.classsight.repository.UserRepository;
import com.classsight.security.SecureTokens;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

/**
 * Email verification: 24-hour single-use tokens. Only SHA-256 hashes are stored;
 * invalid/expired/used tokens all produce the same generic failure.
 */
@Service
public class EmailVerificationService {

    private final UserRepository userRepository;
    private final EmailVerificationTokenRepository tokenRepository;
    private final EmailOutboxService emailOutboxService;
    private final AuthEventService authEventService;
    private final Clock clock;

    public EmailVerificationService(
            UserRepository userRepository,
            EmailVerificationTokenRepository tokenRepository,
            EmailOutboxService emailOutboxService,
            AuthEventService authEventService,
            Clock clock) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.emailOutboxService = emailOutboxService;
        this.authEventService = authEventService;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Transactional
    public boolean verify(String rawToken, String ip, String userAgent) {
        if (rawToken == null || rawToken.isBlank()) {
            return false;
        }
        LocalDateTime now = nowUtc();
        Optional<EmailVerificationToken> found = tokenRepository.findByTokenHash(SecureTokens.hash(rawToken));
        if (found.isEmpty()) {
            return false;
        }
        EmailVerificationToken token = found.get();
        if (token.getUsedAt() != null || token.getExpiresAt() == null || !token.getExpiresAt().isAfter(now)) {
            return false;
        }

        // Atomic single-use claim: a concurrent redeem loses the race.
        int claimed = tokenRepository.markUsedIfUnused(token.getId(), now);
        if (claimed == 0) {
            return false;
        }

        Optional<User> userOpt = userRepository.findById(token.getUserId());
        if (userOpt.isEmpty()) {
            return false;
        }
        User user = userOpt.get();
        user.setEmailVerified(true);
        userRepository.save(user);

        authEventService.record(user.getTenantId(), user.getId(), user.getUsername(),
                AuthEvent.EventType.EMAIL_VERIFIED, ip, userAgent);
        return true;
    }

    /**
     * Always safe to call: sends a fresh verification email only when the user exists
     * and is still unverified. Invalidates all previous unused tokens first.
     */
    @Transactional
    public void resend(String email, String ip, String userAgent) {
        if (email == null || email.isBlank()) {
            return;
        }
        String normalized = email.trim().toLowerCase(java.util.Locale.ROOT);
        Optional<User> userOpt = userRepository.findByEmail(normalized);
        if (userOpt.isEmpty()) {
            return;
        }
        User user = userOpt.get();
        if (Boolean.TRUE.equals(user.getEmailVerified())) {
            return;
        }

        LocalDateTime now = nowUtc();
        tokenRepository.invalidateUnusedForUser(user.getId(), now);

        String rawToken = SecureTokens.generate();
        EmailVerificationToken token = new EmailVerificationToken();
        token.setUserId(user.getId());
        token.setTenantId(user.getTenantId());
        token.setTokenHash(SecureTokens.hash(rawToken));
        token.setExpiresAt(now.plusHours(24));
        token.setUsedAt(null);
        token.setCreatedAt(now);
        tokenRepository.save(token);

        emailOutboxService.enqueue(user.getTenantId(), user.getEmail(), "verification",
                Map.of(
                        "name", user.getFullName() == null ? "" : user.getFullName(),
                        "actionPath", "/verify-email?token="
                ),
                rawToken);

        authEventService.record(user.getTenantId(), user.getId(), user.getUsername(),
                AuthEvent.EventType.VERIFICATION_RESENT, ip, userAgent);
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
