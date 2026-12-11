package com.classsight.security;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SecureTokensTest {

    @Test
    void generates256BitBase64UrlTokens() {
        String token = SecureTokens.generate();
        // 32 bytes -> 43 base64url chars without padding
        assertEquals(43, token.length());
        assertTrue(token.matches("[A-Za-z0-9_-]+"));
        assertFalse(token.contains("="));
    }

    @Test
    void tokensAreUnique() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            assertTrue(seen.add(SecureTokens.generate()));
        }
    }

    @Test
    void hashIsSha256HexAndMatchesConstantTime() {
        String raw = SecureTokens.generate();
        String hash = SecureTokens.hash(raw);
        assertEquals(64, hash.length());
        assertTrue(hash.matches("[0-9a-f]{64}"));
        assertTrue(SecureTokens.matches(raw, hash));
        assertFalse(SecureTokens.matches(SecureTokens.generate(), hash));
        assertFalse(SecureTokens.matches(raw, hash.toUpperCase()));
        assertFalse(SecureTokens.matches(null, hash));
        assertFalse(SecureTokens.matches(raw, null));
    }

    @Test
    void hashIsDeterministic() {
        assertEquals(SecureTokens.hash("abc"), SecureTokens.hash("abc"));
        assertNotEquals(SecureTokens.hash("abc"), SecureTokens.hash("abd"));
    }
}
