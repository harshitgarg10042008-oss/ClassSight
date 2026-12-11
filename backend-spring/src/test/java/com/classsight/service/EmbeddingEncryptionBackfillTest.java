package com.classsight.service;

import com.classsight.entity.Student;
import com.classsight.entity.StudentFaceEmbedding;
import com.classsight.repository.StudentFaceEmbeddingRepository;
import com.classsight.repository.StudentRepository;
import com.classsight.service.crypto.EncryptionKeyService;
import com.classsight.service.crypto.EnvelopeCipher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class EmbeddingEncryptionBackfillTest {

    private StudentFaceEmbeddingRepository embeddingRepository;
    private StudentRepository studentRepository;
    private EmbeddingEncryptionService encryptionService;
    private EmbeddingEncryptionBackfill backfill;

    private static String keySpec(String kid, int seed) {
        byte[] key = new byte[32];
        for (int i = 0; i < key.length; i++) key[i] = (byte) (seed + i);
        return kid + ":" + Base64.getEncoder().encodeToString(key);
    }

    private static List<Double> embedding128() {
        List<Double> values = new ArrayList<>(128);
        for (int i = 0; i < 128; i++) values.add(i * 0.01);
        return values;
    }

    @BeforeEach
    void setUp() {
        embeddingRepository = mock(StudentFaceEmbeddingRepository.class);
        studentRepository = mock(StudentRepository.class);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        EncryptionKeyService keys = new EncryptionKeyService(keySpec("k1", 1));
        EnvelopeCipher cipher = new EnvelopeCipher(keys);
        encryptionService = new EmbeddingEncryptionService(cipher);
        backfill = new EmbeddingEncryptionBackfill(
                embeddingRepository, studentRepository, encryptionService, cipher, txManager, 500);
    }

    @Test
    void backfillEncryptsVerifiesAndNullsPlaintext() {
        StudentFaceEmbedding reference = new StudentFaceEmbedding();
        List<Double> original = embedding128();
        reference.setEmbedding(original);

        when(embeddingRepository.findPendingEncryption(any(Pageable.class)))
                .thenReturn(List.of(reference))
                .thenReturn(List.of());
        when(studentRepository.findPendingPrimaryEncryption(any(Pageable.class)))
                .thenReturn(List.of());

        backfill.run(null);

        assertNull(reference.getEmbedding(), "plaintext column must be nulled after verified encryption");
        assertNotNull(reference.getEmbeddingCiphertext());
        assertNotNull(reference.getEmbeddingNonce());
        assertEquals("k1", reference.getEmbeddingKeyId());
        assertEquals(64, reference.getEmbeddingSha256().length());
        verify(embeddingRepository).save(reference);

        // The stored ciphertext decrypts back to the identical embedding
        assertEquals(original, encryptionService.resolveEmbedding(reference));
    }

    @Test
    void backfillConvertsLegacyStudentPrimaryEmbedding() {
        Student student = new Student();
        student.setId(3L);
        List<Double> original = embedding128();
        student.setFaceEmbedding(original);

        when(embeddingRepository.findPendingEncryption(any(Pageable.class)))
                .thenReturn(List.of());
        when(studentRepository.findPendingPrimaryEncryption(any(Pageable.class)))
                .thenReturn(List.of(student))
                .thenReturn(List.of());

        backfill.run(null);

        assertNull(student.getFaceEmbedding());
        assertNotNull(student.getFaceEmbeddingCiphertext());
        assertEquals("k1", student.getFaceEmbeddingKeyId());
        verify(studentRepository).save(student);
        assertEquals(original, encryptionService.resolvePrimaryEmbedding(student));
    }

    @Test
    void backfillIsIdempotentWhenNothingPending() {
        when(embeddingRepository.findPendingEncryption(any(Pageable.class))).thenReturn(List.of());
        when(studentRepository.findPendingPrimaryEncryption(any(Pageable.class))).thenReturn(List.of());

        backfill.run(null);

        verify(embeddingRepository, never()).save(any());
        verify(studentRepository, never()).save(any());
    }

    @Test
    void storeWritesOnlyCiphertextAndReadsBackIdentically() {
        Student student = new Student();
        List<Double> original = embedding128();

        encryptionService.store(student, original);

        assertNull(student.getFaceEmbedding(), "new writes must never store plaintext");
        assertNotNull(student.getFaceEmbeddingCiphertext());
        assertEquals(original, encryptionService.resolvePrimaryEmbedding(student));
        assertEquals(1, student.getFaceEmbeddings().size());
        StudentFaceEmbedding ref = student.getFaceEmbeddings().get(0);
        assertNull(ref.getEmbedding());
        assertNotNull(ref.getEmbeddingCiphertext());
        assertEquals(original, encryptionService.resolveEmbedding(ref));
        assertTrue(encryptionService.hasPrimaryEmbedding(student));
        assertTrue(encryptionService.hasCiphertext(ref));
    }
}
