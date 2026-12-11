package com.classsight.security;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;

/**
 * Password policy for self-service flows (signup, invite acceptance, password reset):
 * >= 10 chars, not in a small common-password denylist, and not equal to the
 * email address, its local part, or the username.
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 10;

    private static final Set<String> COMMON_PASSWORDS = Set.of(
            "password", "password1", "password123", "passw0rd", "p@ssw0rd", "p@ssword",
            "1234567890", "12345678901", "12345678", "123456789", "qwerty123", "qwertyuiop",
            "letmein123", "welcome123", "admin1234", "administrator", "iloveyou1",
            "monkey123", "dragon123", "football1", "baseball1", "sunshine1", "princess1",
            "shadow123", "master123", "hello12345", "freedom123", "whatever1", "trustno1",
            "classsight", "classsight1", "classsight123", "changeme123", "secret123",
            "abc1234567", "abcd123456", "1q2w3e4r5t", "zaq12wsx", "qazwsxedc",
            "login12345", "starwars1", "superman1", "batman123", "pokemon123",
            "hunter123", "hunter2", "computer1", "internet1", "samsung123",
            "charlie123", "donald123", "michael123", "jordan123", "michelle1"
    );

    private PasswordPolicy() {}

    /** Returns null when the password satisfies the policy, otherwise a short reason code. */
    public static String violation(String password, String email, String username) {
        if (password == null) {
            return "REQUIRED";
        }
        String normalized = Normalizer.normalize(password, Normalizer.Form.NFKC).trim();
        if (normalized.length() < MIN_LENGTH) {
            return "TOO_SHORT";
        }
        String lower = normalized.toLowerCase(Locale.ROOT);
        if (COMMON_PASSWORDS.contains(lower)) {
            return "COMMON_PASSWORD";
        }
        String emailNorm = normalizeComparable(email);
        String usernameNorm = normalizeComparable(username);
        if (!emailNorm.isEmpty() && (lower.equals(emailNorm) || lower.equals(localPart(emailNorm)))) {
            return "MATCHES_EMAIL";
        }
        if (!usernameNorm.isEmpty() && lower.equals(usernameNorm)) {
            return "MATCHES_USERNAME";
        }
        return null;
    }

    public static boolean isValid(String password, String email, String username) {
        return violation(password, email, username) == null;
    }

    private static String normalizeComparable(String value) {
        if (value == null) {
            return "";
        }
        return Normalizer.normalize(value, Normalizer.Form.NFKC).trim().toLowerCase(Locale.ROOT);
    }

    private static String localPart(String normalizedEmail) {
        int at = normalizedEmail.indexOf('@');
        return at > 0 ? normalizedEmail.substring(0, at) : normalizedEmail;
    }
}
