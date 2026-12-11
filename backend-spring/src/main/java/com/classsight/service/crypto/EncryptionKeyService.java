package com.classsight.service.crypto;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Parses and holds the master keys used to wrap per-row data keys for face
 * embedding encryption at rest.
 *
 * Configuration: {@code encryption.master-keys} (env {@code ENCRYPTION_MASTER_KEYS})
 * in the form {@code "kid1:base64key,kid2:base64key"}. Each key must be 32 bytes
 * (AES-256) base64-encoded. The LAST entry in the list is the current
 * encryption key; earlier entries remain valid for decryption only, which is
 * how key rotation works (append a new kid, never remove old ones).
 *
 * The dev profile default is a fixed, publicly known key id {@code dev};
 * {@link com.classsight.config.ProdConfigValidator} refuses it under {@code prod}.
 * Missing or malformed configuration fails fast at startup.
 */
@Component
public class EncryptionKeyService {

    /**
     * Dev-only default: key id {@code dev} wrapping bytes 0x00..0x1F.
     * Publicly known — never acceptable in production.
     */
    public static final String DEV_DEFAULT_VALUE = "dev:AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=";
    public static final String DEV_KEY_ID = "dev";
    private static final byte[] DEV_KEY_BYTES = decodeBase64Key(
            DEV_DEFAULT_VALUE.substring(DEV_DEFAULT_VALUE.indexOf(':') + 1));

    private final Map<String, SecretKeySpec> keysById;
    private final String currentKeyId;

    public EncryptionKeyService(@Value("${encryption.master-keys}") String masterKeysSpec) {
        ParsedKeys parsed = parse(masterKeysSpec);
        this.keysById = parsed.keys();
        this.currentKeyId = parsed.currentKeyId();
    }

    /** The key id used for all new encryption. */
    public String currentKeyId() {
        return currentKeyId;
    }

    /** All known key ids (current + decrypt-only rotation keys). */
    public List<String> keyIds() {
        return List.copyOf(keysById.keySet());
    }

    /** Looks up a key by id; throws CryptoException for unknown ids. */
    public SecretKeySpec keyFor(String keyId) {
        SecretKeySpec key = keysById.get(keyId);
        if (key == null) {
            throw new CryptoException("Unknown embedding encryption key id: " + keyId);
        }
        return key;
    }

    /**
     * True when the spec is blank, equals the dev default, or contains the dev
     * key id / dev key material. Used by ProdConfigValidator under {@code prod}.
     */
    public static boolean isDevKeySpec(String spec) {
        if (spec == null || spec.isBlank()) {
            return true;
        }
        if (spec.trim().equals(DEV_DEFAULT_VALUE)) {
            return true;
        }
        try {
            ParsedKeys parsed = parse(spec);
            for (Map.Entry<String, byte[]> entry : parsed.rawKeys().entrySet()) {
                if (DEV_KEY_ID.equalsIgnoreCase(entry.getKey())
                        || Arrays.equals(entry.getValue(), DEV_KEY_BYTES)) {
                    return true;
                }
            }
        } catch (IllegalStateException ignored) {
            // Malformed specs are reported by the startup parse, not here.
        }
        return false;
    }

    /**
     * Validates a key spec without keeping state; throws IllegalStateException
     * on malformed input. Used by ProdConfigValidator.
     */
    public static void parseForValidation(String spec) {
        parse(spec);
    }

    /**
     * Parses {@code "kid1:base64,kid2:base64"}. Fails fast (IllegalStateException)
     * on blank input, missing colon, bad base64, or non-32-byte keys.
     */
    static ParsedKeys parse(String spec) {
        if (spec == null || spec.isBlank()) {
            throw new IllegalStateException(
                    "encryption.master-keys (ENCRYPTION_MASTER_KEYS) is not configured; "
                            + "expected \"kid1:base64key[,kid2:base64key]\" with 32-byte AES-256 keys");
        }
        Map<String, SecretKeySpec> keys = new LinkedHashMap<>();
        Map<String, byte[]> raw = new LinkedHashMap<>();
        String currentKeyId = null;
        for (String part : spec.split(",")) {
            String entry = part.trim();
            int colon = entry.indexOf(':');
            if (colon <= 0 || colon == entry.length() - 1) {
                throw new IllegalStateException(
                        "Invalid encryption.master-keys entry '" + entry
                                + "'; expected \"kid:base64key\"");
            }
            String kid = entry.substring(0, colon).trim();
            String b64 = entry.substring(colon + 1).trim();
            byte[] keyBytes;
            try {
                keyBytes = Base64.getDecoder().decode(b64);
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException(
                        "Invalid base64 in encryption.master-keys entry for key id '" + kid + "'", e);
            }
            if (keyBytes.length != 32) {
                throw new IllegalStateException(
                        "encryption.master-keys entry '" + kid + "' must decode to 32 bytes (AES-256), got "
                                + keyBytes.length);
            }
            if (keys.put(kid, new SecretKeySpec(keyBytes, "AES")) != null) {
                throw new IllegalStateException("Duplicate encryption key id '" + kid + "'");
            }
            raw.put(kid, keyBytes);
            currentKeyId = kid; // last entry wins: newest appended key encrypts
        }
        return new ParsedKeys(Collections.unmodifiableMap(keys),
                Collections.unmodifiableMap(raw), currentKeyId);
    }

    private static byte[] decodeBase64Key(String b64) {
        return Base64.getDecoder().decode(b64);
    }

    record ParsedKeys(Map<String, SecretKeySpec> keys,
                      Map<String, byte[]> rawKeys,
                      String currentKeyId) {
    }
}
