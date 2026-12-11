package com.classsight.service.crypto;

/**
 * Thrown when embedding ciphertext cannot be decrypted (unknown key id,
 * corrupted ciphertext/nonce, or GCM authentication-tag failure such as a
 * wrong master key). Never swallowed into a silent fallback.
 */
public class CryptoException extends RuntimeException {

    public CryptoException(String message) {
        super(message);
    }

    public CryptoException(String message, Throwable cause) {
        super(message, cause);
    }
}
