package com.classsight.service;

import com.classsight.entity.AuthEvent;
import com.classsight.entity.Tenant;
import com.classsight.entity.User;
import com.classsight.repository.TenantRepository;
import com.classsight.repository.UserRepository;
import com.classsight.security.JwtUtil;
import com.classsight.security.PasswordUpgradeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

@Service
public class AuthService {

    public sealed interface LoginOutcome permits LoginOutcome.Success, LoginOutcome.Failure,
            LoginOutcome.TwoFactorRequired, LoginOutcome.TwoFactorEnrollmentRequired,
            LoginOutcome.PasswordChangeRequired {
        record Success(User user, String accessToken, String rawRefreshToken) implements LoginOutcome {}
        record Failure() implements LoginOutcome {}
        record TwoFactorRequired(String challengeToken) implements LoginOutcome {}
        record TwoFactorEnrollmentRequired(String challengeToken) implements LoginOutcome {}
        record PasswordChangeRequired(String challengeToken) implements LoginOutcome {}
    }

    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final PasswordUpgradeService passwordUpgradeService;
    private final JwtUtil jwtUtil;
    private final RefreshTokenService refreshTokenService;
    private final AuthEventService authEventService;
    private final int maxFailedAttempts;
    private final Duration failureWindow;
    private final Duration lockoutDuration;
    private final Clock clock;
    private final TwoFactorService twoFactorService;

    @Autowired
    public AuthService(
            UserRepository userRepository,
            TenantRepository tenantRepository,
            PasswordUpgradeService passwordUpgradeService,
            JwtUtil jwtUtil,
            RefreshTokenService refreshTokenService,
            AuthEventService authEventService,
            @Value("${auth.lockout.max-attempts:5}") int maxFailedAttempts,
            @Value("${auth.lockout.window:15m}") Duration failureWindow,
            @Value("${auth.lockout.duration:15m}") Duration lockoutDuration,
            Clock clock,
            TwoFactorService twoFactorService) {
        this.userRepository = userRepository;
        this.tenantRepository = tenantRepository;
        this.passwordUpgradeService = passwordUpgradeService;
        this.jwtUtil = jwtUtil;
        this.refreshTokenService = refreshTokenService;
        this.authEventService = authEventService;
        this.maxFailedAttempts = Math.max(1, maxFailedAttempts);
        this.failureWindow = failureWindow != null ? failureWindow : Duration.ofMinutes(15);
        this.lockoutDuration = lockoutDuration != null ? lockoutDuration : Duration.ofMinutes(15);
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.twoFactorService = twoFactorService;
    }

    public AuthService(
            UserRepository userRepository,
            TenantRepository tenantRepository,
            PasswordUpgradeService passwordUpgradeService,
            JwtUtil jwtUtil,
            RefreshTokenService refreshTokenService,
            AuthEventService authEventService,
            int maxFailedAttempts,
            Duration failureWindow,
            Duration lockoutDuration,
            Clock clock) {
        this(userRepository, tenantRepository, passwordUpgradeService, jwtUtil, refreshTokenService,
                authEventService, maxFailedAttempts, failureWindow, lockoutDuration, clock, null);
    }

    @Transactional
    public LoginOutcome authenticate(String usernameOrEmail, String rawPassword, String ip, String userAgent) {
        String identifier = usernameOrEmail == null ? "" : usernameOrEmail.trim();
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);

        Optional<User> userOpt = userRepository.findByUsername(identifier)
                .or(() -> userRepository.findByEmail(identifier));

        if (userOpt.isEmpty()) {
            passwordUpgradeService.runDummyMatch(rawPassword);
            authEventService.record(null, null, identifier, AuthEvent.EventType.LOGIN_FAIL, ip, userAgent);
            return new LoginOutcome.Failure();
        }

        User user = userOpt.get();

        // Check active lockout (run dummy BCrypt to preserve timing parity)
        if (user.getLockedUntil() != null) {
            if (user.getLockedUntil().isAfter(now)) {
                passwordUpgradeService.runDummyMatch(rawPassword);
                authEventService.record(user.getTenantId(), user.getId(), user.getUsername(),
                        AuthEvent.EventType.LOGIN_FAIL, ip, userAgent);
                return new LoginOutcome.Failure();
            } else {
                user.setLockedUntil(null);
                user.setFailedLoginCount(0);
            }
        }

        boolean passwordOk = passwordUpgradeService.matches(rawPassword, user.getPassword());
        if (!passwordOk) {
            recordFailedAttempt(user, now, ip, userAgent);
            return new LoginOutcome.Failure();
        }

        if (!Boolean.TRUE.equals(user.getEnabled())) {
            authEventService.record(user.getTenantId(), user.getId(), user.getUsername(),
                    AuthEvent.EventType.LOGIN_FAIL, ip, userAgent);
            return new LoginOutcome.Failure();
        }

        // B1c: unverified email gets the same generic 401 as a wrong password
        // (the real BCrypt match above already ran, preserving timing parity).
        if (!Boolean.TRUE.equals(user.getEmailVerified())) {
            authEventService.record(user.getTenantId(), user.getId(), user.getUsername(),
                    AuthEvent.EventType.LOGIN_FAIL, ip, userAgent);
            return new LoginOutcome.Failure();
        }

        if (user.getTenantId() != null) {
            Tenant tenant = tenantRepository.findById(user.getTenantId()).orElse(null);
            if (tenant == null || tenant.getStatus() != Tenant.TenantStatus.ACTIVE) {
                authEventService.record(user.getTenantId(), user.getId(), user.getUsername(),
                        AuthEvent.EventType.LOGIN_FAIL, ip, userAgent);
                return new LoginOutcome.Failure();
            }
        }

        // Success: reset lockout counters and upgrade weak password hash if needed
        user.setFailedLoginCount(0);
        user.setLastFailedLoginAt(null);
        user.setLockedUntil(null);
        if (passwordUpgradeService.needsRehash(user.getPassword())) {
            user.setPassword(passwordUpgradeService.encodeStrong(rawPassword));
        }
        userRepository.save(user);

        if (Boolean.TRUE.equals(user.getMustChangePassword())) {
            String challenge = jwtUtil.generateChallengeToken(user, "pwd_change", Duration.ofMinutes(10));
            authEventService.record(user.getTenantId(), user.getId(), user.getUsername(),
                    AuthEvent.EventType.LOGIN_OK, ip, userAgent);
            return new LoginOutcome.PasswordChangeRequired(challenge);
        }

        if (twoFactorService != null) {
            boolean enrolled = twoFactorService.isEnabled(user);
            boolean required = twoFactorService.isRequired(user);
            if (required && !enrolled) {
                if (user.getRole() == User.Role.PLATFORM_OWNER
                        || user.getRole() == User.Role.INSTITUTION_ADMIN) {
                    return new LoginOutcome.TwoFactorEnrollmentRequired(twoFactorService.createLoginChallenge(user));
                }
                authEventService.record(user.getTenantId(), user.getId(), user.getUsername(),
                        AuthEvent.EventType.LOGIN_FAIL, ip, userAgent);
                return new LoginOutcome.Failure();
            }
            if (enrolled || required) {
                return new LoginOutcome.TwoFactorRequired(twoFactorService.createLoginChallenge(user));
            }
        }

        String accessToken = jwtUtil.generateToken(user);
        RefreshTokenService.IssuedToken refresh = refreshTokenService.issueNewFamily(user, ip, userAgent);
        authEventService.record(user.getTenantId(), user.getId(), user.getUsername(),
                AuthEvent.EventType.LOGIN_OK, ip, userAgent);

        return new LoginOutcome.Success(user, accessToken, refresh.rawToken());
    }

    private void recordFailedAttempt(User user, LocalDateTime now, String ip, String userAgent) {
        LocalDateTime lastFail = user.getLastFailedLoginAt();
        int nextCount;
        if (lastFail == null || lastFail.isBefore(now.minus(failureWindow))) {
            nextCount = 1;
        } else {
            nextCount = user.getFailedLoginCount() + 1;
        }
        user.setFailedLoginCount(nextCount);
        user.setLastFailedLoginAt(now);

        boolean lockedNow = nextCount >= maxFailedAttempts;
        if (lockedNow) {
            user.setLockedUntil(now.plus(lockoutDuration));
        }
        userRepository.save(user);

        authEventService.record(user.getTenantId(), user.getId(), user.getUsername(),
                AuthEvent.EventType.LOGIN_FAIL, ip, userAgent);
        if (lockedNow) {
            authEventService.record(user.getTenantId(), user.getId(), user.getUsername(),
                    AuthEvent.EventType.LOCKED, ip, userAgent);
        }
    }
}
