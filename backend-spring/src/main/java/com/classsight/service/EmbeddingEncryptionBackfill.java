package com.classsight.service;

import com.classsight.entity.Student;
import com.classsight.entity.StudentFaceEmbedding;
import com.classsight.repository.StudentFaceEmbeddingRepository;
import com.classsight.repository.StudentRepository;
import com.classsight.service.crypto.CryptoException;
import com.classsight.service.crypto.EmbeddingCodec;
import com.classsight.service.crypto.EnvelopeCipher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

/**
 * B3 startup backfill: converts remaining plaintext face embeddings to the
 * AES-256-GCM envelope columns. Idempotent — rows that already carry
 * ciphertext are never selected, and plaintext is only nulled after a
 * per-row decrypt==original + SHA-256 verification inside the same
 * transaction. Runs once per batch of {@code app.encryption.backfill-batch-size}
 * rows; safe to re-run on every boot until no plaintext rows remain.
 *
 * Disable with {@code app.encryption.backfill-enabled=false}.
 */
@Component
@ConditionalOnProperty(name = "app.encryption.backfill-enabled", havingValue = "true", matchIfMissing = true)
public class EmbeddingEncryptionBackfill implements ApplicationRunner {

    private static final Logger logger = LoggerFactory.getLogger(EmbeddingEncryptionBackfill.class);

    private final StudentFaceEmbeddingRepository embeddingRepository;
    private final StudentRepository studentRepository;
    private final EmbeddingEncryptionService encryptionService;
    private final EnvelopeCipher cipher;
    private final TransactionTemplate transactionTemplate;
    private final int batchSize;

    public EmbeddingEncryptionBackfill(
            StudentFaceEmbeddingRepository embeddingRepository,
            StudentRepository studentRepository,
            EmbeddingEncryptionService encryptionService,
            EnvelopeCipher cipher,
            PlatformTransactionManager transactionManager,
            @Value("${app.encryption.backfill-batch-size:500}") int batchSize) {
        this.embeddingRepository = embeddingRepository;
        this.studentRepository = studentRepository;
        this.encryptionService = encryptionService;
        this.cipher = cipher;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.batchSize = Math.max(1, batchSize);
    }

    @Override
    public void run(ApplicationArguments args) {
        long embeddingRows = backfillReferences();
        long studentRows = backfillPrimaryEmbeddings();
        if (embeddingRows + studentRows > 0) {
            logger.info("Embedding encryption backfill complete: {} reference rows, {} student rows converted",
                    embeddingRows, studentRows);
        } else {
            logger.debug("Embedding encryption backfill: nothing to convert");
        }
    }

    private long backfillReferences() {
        long total = 0;
        while (true) {
            List<StudentFaceEmbedding> batch = embeddingRepository.findPendingEncryption(
                    PageRequest.of(0, batchSize));
            if (batch.isEmpty()) {
                return total;
            }
            Long converted = transactionTemplate.execute(status -> {
                long count = 0;
                for (StudentFaceEmbedding reference : batch) {
                    List<Double> plaintext = reference.getEmbedding();
                    if (plaintext == null || reference.getEmbeddingCiphertext() != null) {
                        continue;
                    }
                    encryptAndVerify(reference, plaintext, payload -> {
                        reference.setEmbeddingCiphertext(payload.ciphertext());
                        reference.setEmbeddingNonce(payload.nonce());
                        reference.setEmbeddingKeyId(payload.keyId());
                        reference.setEmbeddingSha256(payload.sha256Hex());
                    });
                    reference.setEmbedding(null);
                    embeddingRepository.save(reference);
                    count++;
                }
                return count;
            });
            total += converted == null ? 0 : converted;
            logger.info("Embedding backfill: {} student_face_embeddings rows encrypted so far", total);
            if (batch.size() < batchSize) {
                return total;
            }
        }
    }

    private long backfillPrimaryEmbeddings() {
        long total = 0;
        while (true) {
            List<Student> batch = studentRepository.findPendingPrimaryEncryption(
                    PageRequest.of(0, batchSize));
            if (batch.isEmpty()) {
                return total;
            }
            Long converted = transactionTemplate.execute(status -> {
                long count = 0;
                for (Student student : batch) {
                    List<Double> plaintext = student.getFaceEmbedding();
                    if (plaintext == null || student.getFaceEmbeddingCiphertext() != null) {
                        continue;
                    }
                    encryptAndVerify(student, plaintext, payload -> {
                        student.setFaceEmbeddingCiphertext(payload.ciphertext());
                        student.setFaceEmbeddingNonce(payload.nonce());
                        student.setFaceEmbeddingKeyId(payload.keyId());
                        student.setFaceEmbeddingSha256(payload.sha256Hex());
                    });
                    student.setFaceEmbedding(null);
                    studentRepository.save(student);
                    count++;
                }
                return count;
            });
            total += converted == null ? 0 : converted;
            logger.info("Embedding backfill: {} students primary embeddings encrypted so far", total);
            if (batch.size() < batchSize) {
                return total;
            }
        }
    }

    /**
     * Encrypt -> decrypt -> byte-compare -> SHA-256 check. Any mismatch aborts
     * the batch transaction so plaintext is never lost.
     */
    private void encryptAndVerify(Object owner, List<Double> plaintext, PayloadWriter writer) {
        byte[] canonical = EmbeddingCodec.serialize(plaintext);
        EnvelopeCipher.EncryptedPayload payload = cipher.encrypt(canonical);
        byte[] roundTrip = cipher.decrypt(payload.ciphertext(), payload.nonce(), payload.keyId());
        if (!java.util.Arrays.equals(roundTrip, canonical)) {
            throw new CryptoException(
                    "Embedding encryption verification failed for " + owner.getClass().getSimpleName()
                            + " id=" + ownerId(owner) + ": decrypted bytes differ from plaintext");
        }
        if (!payload.sha256Hex().equals(EnvelopeCipher.sha256Hex(canonical))) {
            throw new CryptoException(
                    "Embedding encryption verification failed for " + owner.getClass().getSimpleName()
                            + " id=" + ownerId(owner) + ": SHA-256 mismatch");
        }
        writer.write(payload);
    }

    private static Long ownerId(Object owner) {
        if (owner instanceof StudentFaceEmbedding reference) {
            return reference.getId();
        }
        if (owner instanceof Student student) {
            return student.getId();
        }
        return null;
    }

    private interface PayloadWriter {
        void write(EnvelopeCipher.EncryptedPayload payload);
    }
}
