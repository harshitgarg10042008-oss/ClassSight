package com.classsight.service.crypto;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * AES-256-GCM envelope encryption for face embedding payloads.
 *
 * Each encrypt() call uses a fresh random 96-bit (12-byte) nonce and the
 * current master key from {@link EncryptionKeyService}; the GCM tag is 128
 * bits. decrypt() selects the key by the stored key id so rotated-out keys
 * keep working. A wrong key or tampered ciphertext fails the GCM tag check
 * and surfaces as a {@link CryptoException} — never silent garbage.
 */
@Component
public class EnvelopeCipher {

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final EncryptionKeyService keyService;
    private final SecureRandom secureRandom;

    @Autowired
    public EnvelopeCipher(EncryptionKeyService keyService) {
        this(keyService, new SecureRandom());
    }

    public EnvelopeCipher(EncryptionKeyService keyService, SecureRandom secureRandom) {
        this.keyService = keyService;
        this.secureRandom = secureRandom;
    }

    /** Encrypted payload: ciphertext, nonce, key id used, and SHA-256 hex of the plaintext. */
    public record EncryptedPayload(byte[] ciphertext, byte[] nonce, String keyId, String sha256Hex) {
    }

    public EncryptedPayload encrypt(byte[] plaintext) {
        if (plaintext == null) {
            throw new CryptoException("Cannot encrypt null plaintext");
        }
        byte[] nonce = new byte[NONCE_BYTES];
        secureRandom.nextBytes(nonce);
        String keyId = keyService.currentKeyId();
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, keyService.keyFor(keyId),
                    new GCMParameterSpec(TAG_BITS, nonce));
            byte[] ciphertext = cipher.doFinal(plaintext);
            return new EncryptedPayload(ciphertext, nonce, keyId, sha256Hex(plaintext));
        } catch (GeneralSecurityException e) {
            throw new CryptoException("Failed to encrypt embedding payload with key id '" + keyId + "'", e);
        }
    }

    /**
     * Decrypts a payload previously produced by {@link #encrypt(byte[])}.
     * Throws {@link CryptoException} on unknown key id, corrupted data, or
     * authentication failure (e.g. wrong master key).
     */
    public byte[] decrypt(byte[] ciphertext, byte[] nonce, String keyId) {
        if (ciphertext == null || nonce == null || keyId == null) {
            throw new CryptoException("Incomplete embedding ciphertext (missing ciphertext, nonce, or key id)");
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, keyService.keyFor(keyId),
                    new GCMParameterSpec(TAG_BITS, nonce));
            return cipher.doFinal(ciphertext);
        } catch (CryptoException e) {
            throw e;
        } catch (GeneralSecurityException e) {
            throw new CryptoException(
                    "Failed to decrypt embedding payload with key id '" + keyId
                            + "' (wrong key or corrupted ciphertext)", e);
        }
    }

    /** Lowercase hex SHA-256 of the given bytes. */
    public static String sha256Hex(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

}
