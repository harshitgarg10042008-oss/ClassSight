package com.classsight.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Opaque single-use token utility: 256-bit SecureRandom -> Base64URL raw token,
 * SHA-256 hex at rest, constant-time comparison via MessageDigest.isEqual.
 */
public final class SecureTokens {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int TOKEN_BYTES = 32; // 256 bits

    private SecureTokens() {}

    /** Generates a new raw token (Base64URL, no padding). Never persist this value. */
    public static String generate() {
        byte[] bytes = new byte[TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** SHA-256 hex digest of the raw token — the only form allowed at rest. */
    public static String hash(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    /** Constant-time comparison of a raw token against a stored SHA-256 hex hash. */
    public static boolean matches(String rawToken, String storedHashHex) {
        if (rawToken == null || storedHashHex == null || storedHashHex.isBlank()) {
            return false;
        }
        String candidateHash = hash(rawToken);
        byte[] a = candidateHash.getBytes(StandardCharsets.UTF_8);
        byte[] b = storedHashHex.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(a, b);
    }
}
