package com.classsight.service.crypto;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EnvelopeCipherTest {

    private static String keySpec(String kid, int seed) {
        byte[] key = new byte[32];
        for (int i = 0; i < key.length; i++) {
            key[i] = (byte) (seed + i);
        }
        return kid + ":" + Base64.getEncoder().encodeToString(key);
    }

    private static List<Double> embedding(int dims) {
        List<Double> values = new ArrayList<>(dims);
        for (int i = 0; i < dims; i++) {
            values.add(i * 0.001 - 0.5);
        }
        return values;
    }

    @Test
    void roundTripReturnsIdenticalPlaintext() {
        EnvelopeCipher cipher = new EnvelopeCipher(new EncryptionKeyService(keySpec("k1", 1)));
        byte[] plaintext = EmbeddingCodec.serialize(embedding(128));

        EnvelopeCipher.EncryptedPayload payload = cipher.encrypt(plaintext);

        assertEquals("k1", payload.keyId());
        assertEquals(12, payload.nonce().length);
        assertNotEquals(plaintext.length, payload.ciphertext().length); // GCM tag appended
        assertEquals(64, payload.sha256Hex().length());
        assertArrayEquals(plaintext, cipher.decrypt(payload.ciphertext(), payload.nonce(), payload.keyId()));
    }

    @Test
    void wrongKeyFailsWithCryptoExceptionNotGarbage() {
        EnvelopeCipher writer = new EnvelopeCipher(new EncryptionKeyService(keySpec("k1", 1)));
        EnvelopeCipher wrongKey = new EnvelopeCipher(new EncryptionKeyService(keySpec("k2", 99)));
        // Re-encrypt under k1 id but have the reader only know a DIFFERENT key under same id
        EnvelopeCipher.EncryptedPayload payload = writer.encrypt("secret".getBytes(StandardCharsets.UTF_8));

        // Same key id 'k1' but different key material -> GCM tag failure
        EncryptionKeyService impostorKeys = new EncryptionKeyService(keySpec("k1", 77));
        EnvelopeCipher impostor = new EnvelopeCipher(impostorKeys);
        CryptoException ex = assertThrows(CryptoException.class,
                () -> impostor.decrypt(payload.ciphertext(), payload.nonce(), payload.keyId()));
        assertTrue(ex.getMessage().contains("k1"));

        // Reader that does not know the key id at all
        CryptoException unknown = assertThrows(CryptoException.class,
                () -> wrongKey.decrypt(payload.ciphertext(), payload.nonce(), payload.keyId()));
        assertTrue(unknown.getMessage().contains("k1"));
    }

    @Test
    void keyRotationEncryptsWithNewestAndDecryptsAll() {
        // Rotate: start with k1 only
        EncryptionKeyService single = new EncryptionKeyService(keySpec("k1", 1));
        EnvelopeCipher oldCipher = new EnvelopeCipher(single);
        EnvelopeCipher.EncryptedPayload oldPayload = oldCipher.encrypt("v1".getBytes(StandardCharsets.UTF_8));
        assertEquals("k1", oldPayload.keyId());

        // Rotate in k2 (appended last -> becomes current encryption key)
        EnvelopeCipher rotated = new EnvelopeCipher(
                new EncryptionKeyService(keySpec("k1", 1) + "," + keySpec("k2", 2)));
        EnvelopeCipher.EncryptedPayload newPayload = rotated.encrypt("v2".getBytes(StandardCharsets.UTF_8));
        assertEquals("k2", newPayload.keyId());

        // Both generations decrypt
        assertArrayEquals("v1".getBytes(StandardCharsets.UTF_8),
                rotated.decrypt(oldPayload.ciphertext(), oldPayload.nonce(), oldPayload.keyId()));
        assertArrayEquals("v2".getBytes(StandardCharsets.UTF_8),
                rotated.decrypt(newPayload.ciphertext(), newPayload.nonce(), newPayload.keyId()));
        // And the pre-rotation service still reads its own payloads
        assertArrayEquals("v1".getBytes(StandardCharsets.UTF_8),
                oldCipher.decrypt(oldPayload.ciphertext(), oldPayload.nonce(), oldPayload.keyId()));
    }

    @Test
    void tamperedCiphertextFails() {
        EnvelopeCipher cipher = new EnvelopeCipher(new EncryptionKeyService(keySpec("k1", 1)));
        EnvelopeCipher.EncryptedPayload payload = cipher.encrypt("data".getBytes(StandardCharsets.UTF_8));
        payload.ciphertext()[0] ^= 0xFF;
        assertThrows(CryptoException.class,
                () -> cipher.decrypt(payload.ciphertext(), payload.nonce(), payload.keyId()));
    }

    @Test
    void canonicalSerializationIsDeterministic() {
        List<Double> embedding = embedding(128);
        byte[] first = EmbeddingCodec.serialize(embedding);
        byte[] second = EmbeddingCodec.serialize(embedding);
        assertArrayEquals(first, second);
        assertEquals(embedding, EmbeddingCodec.deserialize(first));

        // Different content -> different bytes
        List<Double> other = new ArrayList<>(embedding);
        other.set(0, other.get(0) + 1e-9);
        assertFalse(java.util.Arrays.equals(first, EmbeddingCodec.serialize(other)));

        // Empty and single-element edge cases
        assertEquals(List.of(), EmbeddingCodec.deserialize(EmbeddingCodec.serialize(List.of())));
        assertEquals(List.of(0.5), EmbeddingCodec.deserialize(EmbeddingCodec.serialize(List.of(0.5))));
    }

    @Test
    void keyServiceParsesRotationListAndRejectsBadSpecs() {
        EncryptionKeyService service = new EncryptionKeyService(
                keySpec("kid-old", 3) + "," + keySpec("kid-new", 4));
        assertEquals("kid-new", service.currentKeyId());
        assertEquals(List.of("kid-old", "kid-new"), service.keyIds());
        assertNotNull(service.keyFor("kid-old"));

        assertThrows(IllegalStateException.class, () -> new EncryptionKeyService(""));
        assertThrows(IllegalStateException.class, () -> new EncryptionKeyService("no-colon-here"));
        assertThrows(IllegalStateException.class, () -> new EncryptionKeyService("k1:not-base64!!!"));
        assertThrows(IllegalStateException.class,
                () -> new EncryptionKeyService("k1:" + Base64.getEncoder().encodeToString(new byte[16])));
        assertThrows(IllegalStateException.class,
                () -> new EncryptionKeyService(keySpec("dup", 1) + "," + keySpec("dup", 2)));
    }

    @Test
    void devKeySpecDetection() {
        assertTrue(EncryptionKeyService.isDevKeySpec(null));
        assertTrue(EncryptionKeyService.isDevKeySpec(""));
        assertTrue(EncryptionKeyService.isDevKeySpec(EncryptionKeyService.DEV_DEFAULT_VALUE));
        // dev kid with different material is still refused
        assertTrue(EncryptionKeyService.isDevKeySpec(keySpec("dev", 5)));
        // dev key material under a different kid is refused
        String devMaterial = EncryptionKeyService.DEV_DEFAULT_VALUE.substring(
                EncryptionKeyService.DEV_DEFAULT_VALUE.indexOf(':') + 1);
        assertTrue(EncryptionKeyService.isDevKeySpec("prod:" + devMaterial));
        assertFalse(EncryptionKeyService.isDevKeySpec(keySpec("prod", 6)));
    }
}
