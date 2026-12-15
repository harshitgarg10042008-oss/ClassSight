package com.classsight.service;

import com.classsight.entity.Tenant;
import com.classsight.entity.TotpRecoveryCode;
import com.classsight.entity.TwoFactorChallenge;
import com.classsight.entity.User;
import com.classsight.entity.UserTotp;
import com.classsight.repository.TenantRepository;
import com.classsight.repository.TotpRecoveryCodeRepository;
import com.classsight.repository.TwoFactorChallengeRepository;
import com.classsight.repository.UserRepository;
import com.classsight.repository.UserTotpRepository;
import com.classsight.security.PasswordUpgradeService;
import com.classsight.security.SecureTokens;
import com.classsight.service.crypto.EnvelopeCipher;
import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TwoFactorService {
    public record Enrollment(String secret, String otpauthUri) {}
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Duration CHALLENGE_TTL = Duration.ofMinutes(5);
    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    private final UserTotpRepository totps;
    private final TotpRecoveryCodeRepository recoveryCodes;
    private final TwoFactorChallengeRepository challenges;
    private final UserRepository users;
    private final TenantRepository tenants;
    private final EnvelopeCipher cipher;
    private final PasswordUpgradeService passwords;
    private final AuthEventService authEvents;
    private final Clock clock;

    public TwoFactorService(UserTotpRepository totps, TotpRecoveryCodeRepository recoveryCodes,
                            TwoFactorChallengeRepository challenges, UserRepository users,
                            TenantRepository tenants, EnvelopeCipher cipher,
                            PasswordUpgradeService passwords, AuthEventService authEvents, Clock clock) {
        this.totps = totps;
        this.recoveryCodes = recoveryCodes;
        this.challenges = challenges;
        this.users = users;
        this.tenants = tenants;
        this.cipher = cipher;
        this.passwords = passwords;
        this.authEvents = authEvents;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    public boolean isEnabled(User user) {
        return user != null && totps.existsByUserIdAndEnabledTrue(user.getId());
    }

    public boolean isRequiredForAdmin(User user) {
        if (user == null || user.getRole() != User.Role.INSTITUTION_ADMIN || user.getTenantId() == null) return false;
        return tenants.findById(user.getTenantId())
                .map(tenant -> Boolean.TRUE.equals(tenant.getRequireTwoFactorForAdmin()))
                .orElse(false);
    }

    /** PLATFORM_OWNER and INSTITUTION_ADMIN always require TOTP (compulsory);
     *  the tenant flag additionally covers the policy check for disabling. */
    public boolean isRequired(User user) {
        if (user == null) return false;
        if (user.getRole() == User.Role.PLATFORM_OWNER) return true;
        if (user.getRole() == User.Role.INSTITUTION_ADMIN) return true;
        return isRequiredForAdmin(user);
    }

    /** Resolves a still-valid, unused login challenge to its user (no code check). */
    @Transactional
    public Optional<User> userForLoginChallenge(String challengeToken) {
        if (challengeToken == null) return Optional.empty();
        TwoFactorChallenge challenge = challenges.lockByTokenHash(SecureTokens.hash(challengeToken)).orElse(null);
        LocalDateTime now = now();
        if (challenge == null || challenge.getUsedAt() != null || challenge.getExpiresAt() == null
                || !challenge.getExpiresAt().isAfter(now) || challenge.getFailedAttempts() >= 5) {
            return Optional.empty();
        }
        return users.findById(challenge.getUserId());
    }

    @Transactional
    public void consumeLoginChallenge(String challengeToken) {
        if (challengeToken == null) return;
        challenges.lockByTokenHash(SecureTokens.hash(challengeToken)).ifPresent(challenge -> {
            challenge.setUsedAt(now());
            challenges.save(challenge);
        });
    }

    @Transactional
    public String createLoginChallenge(User user) {
        challenges.deleteByUserIdAndExpiresAtBefore(user.getId(), now());
        String raw = SecureTokens.generate();
        TwoFactorChallenge challenge = new TwoFactorChallenge();
        challenge.setUserId(user.getId());
        challenge.setTenantId(user.getTenantId());
        challenge.setTokenHash(SecureTokens.hash(raw));
        challenge.setExpiresAt(now().plus(CHALLENGE_TTL));
        challenges.save(challenge);
        return raw;
    }

    @Transactional
    public Enrollment startEnrollment(User user) {
        UserTotp current = totps.lockByUserId(user.getId()).orElse(null);
        if (current != null && Boolean.TRUE.equals(current.getEnabled())) {
            throw new IllegalArgumentException("Two-factor authentication is already enabled");
        }
        byte[] secret = new byte[20];
        RANDOM.nextBytes(secret);
        EnvelopeCipher.EncryptedPayload encrypted = cipher.encrypt(secret);
        UserTotp row = current == null ? new UserTotp() : current;
        row.setUserId(user.getId());
        row.setTenantId(user.getTenantId());
        row.setSecretCiphertext(encrypted.ciphertext());
        row.setSecretNonce(encrypted.nonce());
        row.setSecretKeyId(encrypted.keyId());
        row.setEnabled(false);
        row.setLastVerifiedStep(null);
        row.setFailedAttempts(0);
        row.setLockedUntil(null);
        totps.save(row);
        String encodedSecret = encodeBase32(secret);
        String label = URLEncoder.encode("ClassSight:" + user.getEmail(), StandardCharsets.UTF_8);
        String uri = "otpauth://totp/" + label + "?secret=" + encodedSecret
                + "&issuer=ClassSight&algorithm=SHA1&digits=6&period=30";
        return new Enrollment(encodedSecret, uri);
    }

    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public List<String> confirmEnrollment(User user, String code) {
        UserTotp totp = totps.lockByUserId(user.getId()).orElseThrow(() -> new IllegalArgumentException("Enrollment was not started"));
        ensureNotLocked(totp);
        if (Boolean.TRUE.equals(totp.getEnabled())) throw new IllegalArgumentException("Two-factor authentication is already enabled");
        Long matchedStep = matchingStep(totp, code, false);
        if (matchedStep == null) {
            recordTotpFailure(totp);
            throw new IllegalArgumentException("Invalid verification code");
        }
        totp.setEnabled(true);
        totp.setLastVerifiedStep(matchedStep);
        totp.setFailedAttempts(0);
        totp.setLockedUntil(null);
        totps.save(totp);
        return issueFreshRecoveryCodes(user.getId());
    }

    /**
     * Re-authentication (current password + current live TOTP code) required to
     * invalidate old recovery codes and issue 10 fresh single-use codes.
     */
    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public List<String> regenerateRecoveryCodes(User user, String password, String code) {
        UserTotp totp = verifyReauthForTotpChange(user, password, code);
        totps.save(totp);
        return issueFreshRecoveryCodes(user.getId());
    }

    /**
     * Starts authenticator re-enrollment for an already-enrolled user after
     * confirming current password + current live TOTP code. Keeps the active
     * secret intact until confirmReEnrollment succeeds.
     */
    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public Enrollment startReEnrollment(User user, String password, String currentCode) {
        UserTotp totp = verifyReauthForTotpChange(user, password, currentCode);
        byte[] secret = new byte[20];
        RANDOM.nextBytes(secret);
        EnvelopeCipher.EncryptedPayload encrypted = cipher.encrypt(secret);
        totp.setPendingSecretCiphertext(encrypted.ciphertext());
        totp.setPendingSecretNonce(encrypted.nonce());
        totp.setPendingSecretKeyId(encrypted.keyId());
        totps.save(totp);
        String encodedSecret = encodeBase32(secret);
        return new Enrollment(encodedSecret, buildOtpAuthUri(user, encodedSecret));
    }

    /** Confirms a pending authenticator re-enrollment and rotates recovery codes. */
    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public List<String> confirmReEnrollment(User user, String newCode) {
        UserTotp totp = totps.lockByUserId(user.getId())
                .orElseThrow(() -> new IllegalArgumentException("Two-factor authentication is not enabled"));
        ensureNotLocked(totp);
        if (totp.getPendingSecretCiphertext() == null || totp.getPendingSecretNonce() == null
                || totp.getPendingSecretKeyId() == null) {
            throw new IllegalArgumentException("Re-enrollment was not started");
        }
        Long matchedStep = matchingSecretStep(
                totp.getPendingSecretCiphertext(),
                totp.getPendingSecretNonce(),
                totp.getPendingSecretKeyId(),
                null,
                newCode,
                false);
        if (matchedStep == null) {
            recordTotpFailure(totp);
            throw new IllegalArgumentException("Invalid verification code");
        }
        totp.setSecretCiphertext(totp.getPendingSecretCiphertext());
        totp.setSecretNonce(totp.getPendingSecretNonce());
        totp.setSecretKeyId(totp.getPendingSecretKeyId());
        totp.setPendingSecretCiphertext(null);
        totp.setPendingSecretNonce(null);
        totp.setPendingSecretKeyId(null);
        totp.setEnabled(true);
        totp.setLastVerifiedStep(matchedStep);
        totp.setFailedAttempts(0);
        totp.setLockedUntil(null);
        totps.save(totp);
        return issueFreshRecoveryCodes(user.getId());
    }

    private UserTotp verifyReauthForTotpChange(User user, String password, String code) {
        if (user == null || password == null || !passwords.matches(password, user.getPassword())) {
            throw new SecurityException("Current password was not accepted");
        }
        UserTotp totp = totps.lockByUserId(user.getId())
                .orElseThrow(() -> new IllegalArgumentException("Two-factor authentication is not enabled"));
        if (!Boolean.TRUE.equals(totp.getEnabled())) {
            throw new IllegalArgumentException("Two-factor authentication is not enabled");
        }
        ensureNotLocked(totp);
        Long matchedStep = matchingStep(totp, code, true);
        if (matchedStep == null) {
            recordTotpFailure(totp);
            throw new SecurityException("Authenticator code was not accepted");
        }
        totp.setLastVerifiedStep(matchedStep);
        totp.setFailedAttempts(0);
        totp.setLockedUntil(null);
        return totp;
    }

    private List<String> issueFreshRecoveryCodes(Long userId) {
        recoveryCodes.deleteByUserId(userId);
        List<String> rawCodes = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            String codeValue = generateRecoveryCode();
            TotpRecoveryCode stored = new TotpRecoveryCode();
            stored.setUserId(userId);
            stored.setTokenHash(SecureTokens.hash(normalizeRecoveryCode(codeValue)));
            recoveryCodes.save(stored);
            rawCodes.add(codeValue);
        }
        return List.copyOf(rawCodes);
    }

    private String buildOtpAuthUri(User user, String encodedSecret) {
        String label = URLEncoder.encode("ClassSight:" + user.getEmail(), StandardCharsets.UTF_8);
        return "otpauth://totp/" + label + "?secret=" + encodedSecret
                + "&issuer=ClassSight&algorithm=SHA1&digits=6&period=30";
    }

    @Transactional
    public Optional<User> verifyLogin(String challengeToken, String suppliedCode, String ip, String userAgent) {
        if (challengeToken == null || suppliedCode == null) return Optional.empty();
        TwoFactorChallenge challenge = challenges.lockByTokenHash(SecureTokens.hash(challengeToken)).orElse(null);
        LocalDateTime now = now();
        if (challenge == null || challenge.getUsedAt() != null || challenge.getExpiresAt() == null
                || !challenge.getExpiresAt().isAfter(now) || challenge.getFailedAttempts() >= 5) {
            return Optional.empty();
        }
        User user = users.findById(challenge.getUserId()).orElse(null);
        UserTotp totp = user == null ? null : totps.lockByUserId(user.getId()).orElse(null);
        if (user == null || totp == null || !Boolean.TRUE.equals(totp.getEnabled())) return Optional.empty();
        ensureNotLocked(totp);

        Long matchedStep = matchingStep(totp, suppliedCode, true);
        boolean valid = matchedStep != null;
        if (!valid) valid = consumeRecoveryCode(user.getId(), suppliedCode);
        if (!valid) {
            challenge.setFailedAttempts(challenge.getFailedAttempts() + 1);
            if (challenge.getFailedAttempts() >= 5) challenge.setUsedAt(now);
            challenges.save(challenge);
            recordTotpFailure(totp);
            authEvents.record(user.getTenantId(), user.getId(), user.getUsername(),
                    com.classsight.entity.AuthEvent.EventType.LOGIN_FAIL, ip, userAgent);
            return Optional.empty();
        }
        if (matchedStep != null) totp.setLastVerifiedStep(matchedStep);
        totp.setFailedAttempts(0);
        totp.setLockedUntil(null);
        totps.save(totp);
        challenge.setUsedAt(now);
        challenges.save(challenge);
        user.setFailedLoginCount(0);
        user.setLastFailedLoginAt(null);
        user.setLockedUntil(null);
        users.save(user);
        authEvents.record(user.getTenantId(), user.getId(), user.getUsername(),
                com.classsight.entity.AuthEvent.EventType.LOGIN_OK, ip, userAgent);
        return Optional.of(user);
    }

    /**
     * Re-authentication check for sensitive owner actions: verifies a current
     * TOTP (or unused recovery code) for the user WITHOUT a login challenge.
     * Updates lastVerifiedStep on success; records failures like login.
     */
    @Transactional
    public boolean verifyUserCode(User user, String suppliedCode, String ip, String userAgent) {
        if (user == null || suppliedCode == null || suppliedCode.isBlank()) return false;
        UserTotp totp = totps.lockByUserId(user.getId()).orElse(null);
        if (totp == null || !Boolean.TRUE.equals(totp.getEnabled())) return false;
        try {
            ensureNotLocked(totp);
        } catch (IllegalArgumentException e) {
            return false;
        }
        Long matchedStep = matchingStep(totp, suppliedCode, true);
        boolean valid = matchedStep != null;
        if (!valid) valid = consumeRecoveryCode(user.getId(), suppliedCode);
        if (!valid) {
            recordTotpFailure(totp);
            authEvents.record(user.getTenantId(), user.getId(), user.getUsername(),
                    com.classsight.entity.AuthEvent.EventType.LOGIN_FAIL, ip, userAgent);
            return false;
        }
        if (matchedStep != null) totp.setLastVerifiedStep(matchedStep);
        totp.setFailedAttempts(0);
        totp.setLockedUntil(null);
        totps.save(totp);
        return true;
    }

    @Transactional
    public boolean disable(User user, String password, String code) {
        if (password == null || !passwords.matches(password, user.getPassword())) return false;
        UserTotp totp = totps.lockByUserId(user.getId()).orElse(null);
        if (totp == null || !Boolean.TRUE.equals(totp.getEnabled())) return false;
        ensureNotLocked(totp);
        Long matchedStep = matchingStep(totp, code, true);
        boolean valid = matchedStep != null;
        if (!valid) valid = consumeRecoveryCode(user.getId(), code);
        if (!valid) {
            recordTotpFailure(totp);
            return false;
        }
        totps.delete(totp);
        recoveryCodes.deleteByUserId(user.getId());
        return true;
    }

    @Transactional
    public boolean setAdminRequirement(Long tenantId, boolean required) {
        Tenant tenant = tenants.findById(tenantId).orElseThrow();
        if (required) {
            for (User admin : users.findByTenantIdAndRole(tenantId, User.Role.INSTITUTION_ADMIN)) {
                if (!totps.existsByUserIdAndEnabledTrue(admin.getId())) return false;
            }
        }
        tenant.setRequireTwoFactorForAdmin(required);
        tenants.save(tenant);
        return true;
    }

    public boolean isAdminRequirementEnabled(Long tenantId) {
        return tenants.findById(tenantId).map(t -> Boolean.TRUE.equals(t.getRequireTwoFactorForAdmin())).orElse(false);
    }

    private Long matchingStep(UserTotp totp, String code, boolean rejectReplay) {
        return matchingSecretStep(
                totp.getSecretCiphertext(),
                totp.getSecretNonce(),
                totp.getSecretKeyId(),
                totp.getLastVerifiedStep(),
                code,
                rejectReplay);
    }

    private Long matchingSecretStep(byte[] ciphertext, byte[] nonce, String keyId,
                                    Long lastVerifiedStep, String code, boolean rejectReplay) {
        if (code == null || !code.matches("\\d{6}")) return null;
        byte[] secret = cipher.decrypt(ciphertext, nonce, keyId);
        long current = clock.instant().getEpochSecond() / 30;
        for (long step : new long[]{current, current - 1, current + 1}) {
            if (step < 0 || (rejectReplay && lastVerifiedStep != null && step <= lastVerifiedStep)) continue;
            if (codeAt(secret, step).equals(code)) return step;
        }
        return null;
    }

    private boolean consumeRecoveryCode(Long userId, String code) {
        String normalized = normalizeRecoveryCode(code);
        if (normalized.isEmpty()) return false;
        TotpRecoveryCode record = recoveryCodes.findByUserIdAndTokenHashAndUsedAtIsNull(
                userId, SecureTokens.hash(normalized)).orElse(null);
        return record != null && recoveryCodes.markUsed(record.getId(), now()) == 1;
    }

    private void ensureNotLocked(UserTotp totp) {
        if (totp.getLockedUntil() != null && totp.getLockedUntil().isAfter(now())) {
            throw new IllegalArgumentException("Two-factor verification is temporarily locked");
        }
    }

    private void recordTotpFailure(UserTotp totp) {
        int failures = totp.getFailedAttempts() + 1;
        totp.setFailedAttempts(failures);
        if (failures >= 5) totp.setLockedUntil(now().plusMinutes(15));
        totps.save(totp);
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    static String codeAt(byte[] secret, long step) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret, "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(step).array());
            int offset = hash[hash.length - 1] & 0x0f;
            int binary = ((hash[offset] & 0x7f) << 24) | ((hash[offset + 1] & 0xff) << 16)
                    | ((hash[offset + 2] & 0xff) << 8) | (hash[offset + 3] & 0xff);
            return String.format(Locale.ROOT, "%06d", binary % 1_000_000);
        } catch (Exception e) {
            throw new IllegalStateException("TOTP calculation failed", e);
        }
    }

    private static String encodeBase32(byte[] data) {
        StringBuilder out = new StringBuilder();
        int buffer = 0;
        int bitsLeft = 0;
        for (byte value : data) {
            buffer = (buffer << 8) | (value & 0xff);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                out.append(BASE32.charAt((buffer >> (bitsLeft - 5)) & 31));
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) out.append(BASE32.charAt((buffer << (5 - bitsLeft)) & 31));
        return out.toString();
    }

    static byte[] decodeBase32(String value) {
        String input = value.replace("=", "").toUpperCase(Locale.ROOT);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int buffer = 0;
        int bitsLeft = 0;
        for (char c : input.toCharArray()) {
            int digit = BASE32.indexOf(c);
            if (digit < 0) throw new IllegalArgumentException("Invalid TOTP secret");
            buffer = (buffer << 5) | digit;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                bytes.write((buffer >> (bitsLeft - 8)) & 0xff);
                bitsLeft -= 8;
            }
        }
        return bytes.toByteArray();
    }

    private static String generateRecoveryCode() {
        byte[] bytes = new byte[6];
        RANDOM.nextBytes(bytes);
        String hex = java.util.HexFormat.of().withUpperCase().formatHex(bytes);
        return hex.substring(0, 4) + "-" + hex.substring(4, 8) + "-" + hex.substring(8, 12);
    }

    private static String normalizeRecoveryCode(String code) {
        return code == null ? "" : code.replace("-", "").replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }
}
