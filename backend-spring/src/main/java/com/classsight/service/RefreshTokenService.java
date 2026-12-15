package com.classsight.service;

import com.classsight.entity.AuthEvent;
import com.classsight.entity.RefreshToken;
import com.classsight.entity.Tenant;
import com.classsight.entity.User;
import com.classsight.repository.RefreshTokenRepository;
import com.classsight.repository.TenantRepository;
import com.classsight.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class RefreshTokenService {

    public record IssuedToken(String rawToken, RefreshToken entity) {}

    public sealed interface RotationResult permits RotationResult.Rotated, RotationResult.RaceConflict, RotationResult.InvalidOrRevoked, RotationResult.ReuseDetected {
        record Rotated(String rawToken, User user, RefreshToken entity) implements RotationResult {}
        record RaceConflict() implements RotationResult {}
        record InvalidOrRevoked() implements RotationResult {}
        record ReuseDetected() implements RotationResult {}
    }

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final AuthEventService authEventService;
    private final Duration refreshTokenTtl;
    private final Duration raceWindow;
    private final Clock clock;

    @Autowired
    public RefreshTokenService(
            RefreshTokenRepository refreshTokenRepository,
            UserRepository userRepository,
            TenantRepository tenantRepository,
            AuthEventService authEventService,
            @Value("${auth.refresh-token-ttl:14d}") Duration refreshTokenTtl,
            @Value("${auth.refresh-race-window:10s}") Duration raceWindow,
            Clock clock) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.userRepository = userRepository;
        this.tenantRepository = tenantRepository;
        this.authEventService = authEventService;
        this.refreshTokenTtl = refreshTokenTtl != null ? refreshTokenTtl : Duration.ofDays(14);
        this.raceWindow = raceWindow != null ? raceWindow : Duration.ofSeconds(10);
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Transactional
    public IssuedToken issueNewFamily(User user, String ip, String userAgent) {
        LocalDateTime now = nowUtc();
        return createAndSave(user.getId(), user.getTenantId(), UUID.randomUUID(), null, now, ip, userAgent);
    }

    @Transactional
    public RotationResult rotate(String rawToken, String ip, String userAgent) {
        if (rawToken == null || rawToken.isBlank()) {
            return new RotationResult.InvalidOrRevoked();
        }
        String hash = sha256Hex(rawToken);
        Optional<RefreshToken> found = refreshTokenRepository.findByTokenHash(hash);
        if (found.isEmpty()) {
            return new RotationResult.InvalidOrRevoked();
        }

        RefreshToken token = found.get();
        LocalDateTime now = nowUtc();

        if (token.getRevokedAt() != null) {
            return new RotationResult.InvalidOrRevoked();
        }

        if (token.getUsedAt() != null) {
            return handleAlreadyUsed(token, now, ip, userAgent);
        }

        if (!token.getExpiresAt().isAfter(now)) {
            return new RotationResult.InvalidOrRevoked();
        }

        Optional<User> userOpt = userRepository.findById(token.getUserId());
        if (userOpt.isEmpty()) {
            return new RotationResult.InvalidOrRevoked();
        }
        User user = userOpt.get();
        if (!Boolean.TRUE.equals(user.getEnabled())) {
            return new RotationResult.InvalidOrRevoked();
        }
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
            return new RotationResult.InvalidOrRevoked();
        }

        if (user.getTenantId() != null) {
            Optional<Tenant> tenantOpt = tenantRepository.findById(user.getTenantId());
            if (tenantOpt.isEmpty() || tenantOpt.get().getStatus() != Tenant.TenantStatus.ACTIVE) {
                return new RotationResult.InvalidOrRevoked();
            }
        }

        int updated = refreshTokenRepository.markUsedIfUnused(token.getId(), now);
        if (updated == 0) {
            return handleAlreadyUsed(token, now, ip, userAgent);
        }

        IssuedToken next = createAndSave(
                user.getId(),
                user.getTenantId(),
                token.getFamilyId(),
                token.getId(),
                now,
                ip,
                userAgent
        );
        authEventService.record(
                user.getTenantId(),
                user.getId(),
                user.getUsername(),
                AuthEvent.EventType.REFRESH,
                ip,
                userAgent
        );
        return new RotationResult.Rotated(next.rawToken(), user, next.entity());
    }

    @Transactional
    public Optional<RefreshToken> revokeFamilyByRawToken(String rawToken, String reason) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        String hash = sha256Hex(rawToken);
        Optional<RefreshToken> found = refreshTokenRepository.findByTokenHash(hash);
        found.ifPresent(token -> refreshTokenRepository.revokeFamily(token.getFamilyId(), nowUtc(), reason));
        return found;
    }

    @Transactional(readOnly = true)
    public List<RefreshToken> activeTokensForUser(User user) {
        return refreshTokenRepository.findActiveForUser(user.getId(), nowUtc());
    }

    @Transactional
    public boolean revokeFamilyForUser(User user, UUID familyId, String ip, String userAgent) {
        List<RefreshToken> tokens = refreshTokenRepository.findByFamilyId(familyId);
        if (tokens.isEmpty() || tokens.stream().noneMatch(t -> user.getId().equals(t.getUserId()))) {
            return false;
        }
        refreshTokenRepository.revokeFamily(familyId, nowUtc(), "USER_REVOKED");
        authEventService.record(user.getTenantId(), user.getId(), user.getUsername(),
                AuthEvent.EventType.LOGOUT, ip, userAgent);
        return true;
    }

    @Transactional
    public void revokeAllForUser(User user, String ip, String userAgent) {
        refreshTokenRepository.revokeAllForUser(user.getId(), nowUtc(), "LOGOUT_ALL");
        authEventService.record(
                user.getTenantId(),
                user.getId(),
                user.getUsername(),
                AuthEvent.EventType.LOGOUT_ALL,
                ip,
                userAgent
        );
    }

    @Transactional(readOnly = true)
    public Optional<UUID> findFamilyIdByRawToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        return refreshTokenRepository.findByTokenHash(sha256Hex(rawToken)).map(RefreshToken::getFamilyId);
    }

    @Transactional
    public int revokeOtherFamiliesForUser(User user, UUID keepFamilyId, String ip, String userAgent) {
        int count = keepFamilyId == null
                ? refreshTokenRepository.revokeAllForUser(user.getId(), nowUtc(), "USER_REVOKED_OTHERS")
                : refreshTokenRepository.revokeOtherFamiliesForUser(user.getId(), keepFamilyId, nowUtc(), "USER_REVOKED_OTHERS");
        authEventService.record(
                user.getTenantId(),
                user.getId(),
                user.getUsername(),
                AuthEvent.EventType.LOGOUT_ALL,
                ip,
                userAgent
        );
        return count;
    }

    private RotationResult handleAlreadyUsed(RefreshToken token, LocalDateTime now, String ip, String userAgent) {
        List<RefreshToken> successors = refreshTokenRepository.findByParentId(token.getId());
        for (RefreshToken successor : successors) {
            if (successor.getIssuedAt() != null) {
                Duration elapsed = Duration.between(successor.getIssuedAt(), now);
                if (!elapsed.isNegative() && elapsed.compareTo(raceWindow) < 0) {
                    return new RotationResult.RaceConflict();
                }
            }
        }

        refreshTokenRepository.revokeFamily(token.getFamilyId(), now, "REUSE_DETECTED");
        String username = userRepository.findById(token.getUserId()).map(User::getUsername).orElse(null);
        authEventService.record(
                token.getTenantId(),
                token.getUserId(),
                username,
                AuthEvent.EventType.REFRESH_REUSE,
                ip,
                userAgent
        );
        return new RotationResult.ReuseDetected();
    }

    private IssuedToken createAndSave(
            Long userId,
            Long tenantId,
            UUID familyId,
            Long parentId,
            LocalDateTime now,
            String ip,
            String userAgent) {
        String rawToken = generateOpaqueToken();
        RefreshToken entity = new RefreshToken();
        entity.setUserId(userId);
        entity.setTenantId(tenantId);
        entity.setFamilyId(familyId);
        entity.setParentId(parentId);
        entity.setTokenHash(sha256Hex(rawToken));
        entity.setIssuedAt(now);
        entity.setExpiresAt(now.plus(refreshTokenTtl));
        entity.setIp(truncate(ip, 64));
        entity.setUserAgent(truncate(userAgent, 512));
        entity.setCreatedAt(now);
        RefreshToken saved = refreshTokenRepository.save(entity);
        return new IssuedToken(rawToken, saved);
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    public static String generateOpaqueToken() {
        byte[] bytes = new byte[32]; // 256 bits
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String sha256Hex(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static String truncate(String val, int maxLen) {
        if (val == null) {
            return null;
        }
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }
}
