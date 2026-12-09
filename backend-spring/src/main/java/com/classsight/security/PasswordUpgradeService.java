package com.classsight.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class PasswordUpgradeService {

    private static final Pattern BCRYPT_COST_PATTERN = Pattern.compile("^(?:\\{bcrypt\\})?\\$2[aby]\\$(\\d{2})\\$.*");
    private static final Pattern ARGON2_PATTERN = Pattern.compile("^(?:\\{argon2\\})?\\$argon2(?:id|i|d)\\$.*");

    private final int targetBcryptCost;
    private final BCryptPasswordEncoder bcryptEncoder;
    private final PasswordEncoder verifyingEncoder;
    private final String dummyHash;

    public PasswordUpgradeService(@Value("${auth.password.bcrypt-cost:10}") int targetBcryptCost) {
        this.targetBcryptCost = Math.max(10, targetBcryptCost);
        this.bcryptEncoder = new BCryptPasswordEncoder(this.targetBcryptCost);
        this.verifyingEncoder = buildVerifyingEncoder(this.bcryptEncoder);
        this.dummyHash = this.bcryptEncoder.encode("classsight-dummy-timing-parity-secret");
    }

    @SuppressWarnings("deprecation")
    private static PasswordEncoder buildVerifyingEncoder(BCryptPasswordEncoder bcrypt) {
        Map<String, PasswordEncoder> encoders = new HashMap<>();
        encoders.put("bcrypt", bcrypt);
        encoders.put("noop", org.springframework.security.crypto.password.NoOpPasswordEncoder.getInstance());
        encoders.put("pbkdf2", Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8());
        encoders.put("SHA-256", new org.springframework.security.crypto.password.MessageDigestPasswordEncoder("SHA-256"));
        DelegatingPasswordEncoder delegating = new DelegatingPasswordEncoder("bcrypt", encoders);
        delegating.setDefaultPasswordEncoderForMatches(bcrypt);
        return delegating;
    }

    public boolean matches(String rawPassword, String encodedPassword) {
        if (rawPassword == null || encodedPassword == null || encodedPassword.isBlank()) {
            return false;
        }
        try {
            return verifyingEncoder.matches(rawPassword, encodedPassword);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public void runDummyMatch(String rawPassword) {
        bcryptEncoder.matches(rawPassword == null ? "" : rawPassword, dummyHash);
    }

    public String encodeStrong(String rawPassword) {
        return bcryptEncoder.encode(rawPassword);
    }

    public boolean needsRehash(String encodedPassword) {
        if (encodedPassword == null || encodedPassword.isBlank()) {
            return true;
        }
        if (ARGON2_PATTERN.matcher(encodedPassword).matches()) {
            return false;
        }
        Matcher m = BCRYPT_COST_PATTERN.matcher(encodedPassword);
        if (m.matches()) {
            int cost = Integer.parseInt(m.group(1));
            return cost < 10;
        }
        return true;
    }

    public PasswordEncoder getVerifyingEncoder() {
        return verifyingEncoder;
    }
}
