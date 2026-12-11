package com.classsight.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.List;

@Entity
@Table(name = "student_face_embeddings")
public class StudentFaceEmbedding extends TenantScopedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @Column(name = "embedding")
    private List<Double> embedding;

    // B3: AES-256-GCM envelope columns. Plaintext `embedding` is NULL for all
    // new writes and is nulled by the verified backfill for legacy rows.
    @Column(name = "embedding_ciphertext")
    private byte[] embeddingCiphertext;

    @Column(name = "embedding_nonce")
    private byte[] embeddingNonce;

    @Column(name = "embedding_key_id", length = 64)
    private String embeddingKeyId;

    @Column(name = "embedding_sha256", columnDefinition = "char(64)")
    private String embeddingSha256;

    @Column(name = "model_version", nullable = false)
    private String modelVersion = "facenet-vggface2-128d-v1";

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public Student getStudent() {
        return student;
    }

    public void setStudent(Student student) {
        this.student = student;
    }

    public List<Double> getEmbedding() {
        return embedding;
    }

    public void setEmbedding(List<Double> embedding) {
        this.embedding = embedding;
    }

    public byte[] getEmbeddingCiphertext() {
        return embeddingCiphertext;
    }

    public void setEmbeddingCiphertext(byte[] embeddingCiphertext) {
        this.embeddingCiphertext = embeddingCiphertext;
    }

    public byte[] getEmbeddingNonce() {
        return embeddingNonce;
    }

    public void setEmbeddingNonce(byte[] embeddingNonce) {
        this.embeddingNonce = embeddingNonce;
    }

    public String getEmbeddingKeyId() {
        return embeddingKeyId;
    }

    public void setEmbeddingKeyId(String embeddingKeyId) {
        this.embeddingKeyId = embeddingKeyId;
    }

    public String getEmbeddingSha256() {
        return embeddingSha256;
    }

    public void setEmbeddingSha256(String embeddingSha256) {
        this.embeddingSha256 = embeddingSha256;
    }

    public String getModelVersion() {
        return modelVersion;
    }

    public void setModelVersion(String modelVersion) {
        this.modelVersion = modelVersion;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
