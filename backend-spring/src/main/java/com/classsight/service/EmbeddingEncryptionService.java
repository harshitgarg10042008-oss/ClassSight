package com.classsight.service;

import com.classsight.entity.Student;
import com.classsight.entity.StudentFaceEmbedding;
import com.classsight.service.crypto.CryptoException;
import com.classsight.service.crypto.EmbeddingCodec;
import com.classsight.service.crypto.EncryptionKeyService;
import com.classsight.service.crypto.EnvelopeCipher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;

/**
 * Facade between JPA entities and the envelope cipher for face embeddings
 * (B3 encryption at rest).
 *
 * Write path ({@link #store(Student, List)}): canonical-serialize the
 * embedding, AES-256-GCM encrypt with the current key id, persist ONLY the
 * ciphertext/nonce/keyId/sha256 columns and set the plaintext column to NULL
 * immediately — new writes never store plaintext.
 *
 * Read path ({@link #resolveEmbedding(StudentFaceEmbedding)} /
 * {@link #resolvePrimaryEmbedding(Student)}): rows that carry ciphertext are
 * decrypted in memory; rows that still carry plaintext (pre-backfill) are
 * returned as-is so recognition keeps working during the transition.
 */
@Service
public class EmbeddingEncryptionService {

    private final EnvelopeCipher cipher;

    @Autowired
    public EmbeddingEncryptionService(EncryptionKeyService keyService) {
        this(new EnvelopeCipher(keyService));
    }

    public EmbeddingEncryptionService(EnvelopeCipher cipher) {
        this.cipher = cipher;
    }

    /** Encrypts a canonical embedding; returns ciphertext bundle with SHA-256 of plaintext. */
    public EnvelopeCipher.EncryptedPayload encrypt(List<Double> embedding) {
        return cipher.encrypt(EmbeddingCodec.serialize(embedding));
    }

    /** Decrypts ciphertext back to the canonical List<Double>. */
    public List<Double> decrypt(byte[] ciphertext, byte[] nonce, String keyId) {
        return EmbeddingCodec.deserialize(cipher.decrypt(ciphertext, nonce, keyId));
    }

    /**
     * Persists an embedding for a student: encrypts once for the legacy
     * students.face_embedding columns AND once for a new
     * student_face_embeddings reference row; both plaintext columns are NULL.
     */
    public void store(Student student, List<Double> embedding) {
        EnvelopeCipher.EncryptedPayload primary = encrypt(embedding);
        student.setFaceEmbedding(null);
        student.setFaceEmbeddingCiphertext(primary.ciphertext());
        student.setFaceEmbeddingNonce(primary.nonce());
        student.setFaceEmbeddingKeyId(primary.keyId());
        student.setFaceEmbeddingSha256(primary.sha256Hex());

        StudentFaceEmbedding reference = newReference(embedding);
        reference.setStudent(student);
        if (student.getFaceEmbeddings() == null) {
            student.setFaceEmbeddings(new java.util.ArrayList<>());
        }
        student.getFaceEmbeddings().add(reference);
    }

    /** Creates a detached StudentFaceEmbedding carrying only ciphertext columns. */
    public StudentFaceEmbedding newReference(List<Double> embedding) {
        EnvelopeCipher.EncryptedPayload enc = encrypt(embedding);
        StudentFaceEmbedding reference = new StudentFaceEmbedding();
        reference.setEmbedding(null);
        reference.setEmbeddingCiphertext(enc.ciphertext());
        reference.setEmbeddingNonce(enc.nonce());
        reference.setEmbeddingKeyId(enc.keyId());
        reference.setEmbeddingSha256(enc.sha256Hex());
        return reference;
    }

    /**
     * Resolves a reference row to its plaintext embedding: decrypts when
     * ciphertext is present, falls back to the legacy plaintext column during
     * the transition. Returns null when the row carries no embedding at all.
     */
    public List<Double> resolveEmbedding(StudentFaceEmbedding reference) {
        if (reference == null) {
            return null;
        }
        if (reference.getEmbeddingCiphertext() != null) {
            return decrypt(reference.getEmbeddingCiphertext(), reference.getEmbeddingNonce(),
                    reference.getEmbeddingKeyId());
        }
        return reference.getEmbedding();
    }

    /** Resolves the legacy primary embedding column (ciphertext first, plaintext fallback). */
    public List<Double> resolvePrimaryEmbedding(Student student) {
        if (student == null) {
            return null;
        }
        if (student.getFaceEmbeddingCiphertext() != null) {
            return decrypt(student.getFaceEmbeddingCiphertext(), student.getFaceEmbeddingNonce(),
                    student.getFaceEmbeddingKeyId());
        }
        return student.getFaceEmbedding();
    }

    /** True when the reference row stores an encrypted embedding. */
    public boolean hasCiphertext(StudentFaceEmbedding reference) {
        return reference != null && reference.getEmbeddingCiphertext() != null
                && reference.getEmbeddingNonce() != null && reference.getEmbeddingKeyId() != null
                && reference.getEmbeddingSha256() != null;
    }

    /** True when the student has any stored primary embedding (cipher or legacy plaintext). */
    public boolean hasPrimaryEmbedding(Student student) {
        if (student == null) {
            return false;
        }
        if (student.getFaceEmbeddingCiphertext() != null) {
            return true;
        }
        List<Double> plaintext = student.getFaceEmbedding();
        return plaintext != null && !plaintext.isEmpty();
    }

    /**
     * Verifies a just-encrypted payload the same way the backfill does:
     * decrypt must reproduce the canonical plaintext bytes and the stored
     * SHA-256 must match.
     */
    public void verifyRoundTrip(EnvelopeCipher.EncryptedPayload payload, List<Double> original) {
        byte[] canonical = EmbeddingCodec.serialize(original);
        byte[] decrypted = cipher.decrypt(payload.ciphertext(), payload.nonce(), payload.keyId());
        if (!Arrays.equals(decrypted, canonical)) {
            throw new CryptoException("Embedding encryption self-check failed: decrypted bytes differ");
        }
        if (!payload.sha256Hex().equals(EnvelopeCipher.sha256Hex(canonical))) {
            throw new CryptoException("Embedding encryption self-check failed: SHA-256 mismatch");
        }
    }

    /** Clears every embedding column on the student (biometric deletion paths). */
    public void clear(Student student) {
        student.setFaceEmbedding(null);
        student.setFaceEmbeddingCiphertext(null);
        student.setFaceEmbeddingNonce(null);
        student.setFaceEmbeddingKeyId(null);
        student.setFaceEmbeddingSha256(null);
    }
}
