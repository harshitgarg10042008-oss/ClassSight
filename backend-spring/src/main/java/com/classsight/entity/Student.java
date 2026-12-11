package com.classsight.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "students")
public class Student extends TenantScopedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    @Column(nullable = false)
    private String rollNumber;

    @NotBlank
    @Column(nullable = false)
    private String firstName;

    @Column(nullable = false)
    private String lastName = "";

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Column(nullable = false)
    private Boolean active = true;

    @Column(name = "face_embedding")
    private List<Double> faceEmbedding;

    // B3: AES-256-GCM envelope columns for the legacy primary embedding.
    // Plaintext `face_embedding` is NULL for all new writes and is nulled by
    // the verified backfill for legacy rows.
    @Column(name = "face_embedding_ciphertext")
    private byte[] faceEmbeddingCiphertext;

    @Column(name = "face_embedding_nonce")
    private byte[] faceEmbeddingNonce;

    @Column(name = "face_embedding_key_id", length = 64)
    private String faceEmbeddingKeyId;

    @Column(name = "face_embedding_sha256", columnDefinition = "char(64)")
    private String faceEmbeddingSha256;

    @Column(name = "face_photo_path", columnDefinition = "text")
    private String facePhotoPath;

    @OneToMany(mappedBy = "student", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    private List<StudentFaceEmbedding> faceEmbeddings = new ArrayList<>();

    @Column(name = "consent_given", nullable = false)
    private Boolean consentGiven = false;

    @Column(name = "consented_at")
    private LocalDateTime consentedAt;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "consented_by")
    private User consentedBy;

    @ManyToOne
    @JoinColumn(name = "class_section_id", nullable = false)
    private ClassSection classSection;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    // Getters and Setters
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getRollNumber() {
        return rollNumber;
    }

    public void setRollNumber(String rollNumber) {
        this.rollNumber = rollNumber;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public LocalDate getDateOfBirth() {
        return dateOfBirth;
    }

    public void setDateOfBirth(LocalDate dateOfBirth) {
        this.dateOfBirth = dateOfBirth;
    }

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
    }

    public String getFacePhotoPath() { return facePhotoPath; }
    public void setFacePhotoPath(String facePhotoPath) { this.facePhotoPath = facePhotoPath; }

    public List<Double> getFaceEmbedding() {
        return faceEmbedding;
    }

    public void setFaceEmbedding(List<Double> faceEmbedding) {
        this.faceEmbedding = faceEmbedding;
    }

    public byte[] getFaceEmbeddingCiphertext() {
        return faceEmbeddingCiphertext;
    }

    public void setFaceEmbeddingCiphertext(byte[] faceEmbeddingCiphertext) {
        this.faceEmbeddingCiphertext = faceEmbeddingCiphertext;
    }

    public byte[] getFaceEmbeddingNonce() {
        return faceEmbeddingNonce;
    }

    public void setFaceEmbeddingNonce(byte[] faceEmbeddingNonce) {
        this.faceEmbeddingNonce = faceEmbeddingNonce;
    }

    public String getFaceEmbeddingKeyId() {
        return faceEmbeddingKeyId;
    }

    public void setFaceEmbeddingKeyId(String faceEmbeddingKeyId) {
        this.faceEmbeddingKeyId = faceEmbeddingKeyId;
    }

    public String getFaceEmbeddingSha256() {
        return faceEmbeddingSha256;
    }

    public void setFaceEmbeddingSha256(String faceEmbeddingSha256) {
        this.faceEmbeddingSha256 = faceEmbeddingSha256;
    }

    public void setFaceEmbeddings(List<StudentFaceEmbedding> faceEmbeddings) {
        this.faceEmbeddings = faceEmbeddings;
    }

    public List<StudentFaceEmbedding> getFaceEmbeddings() {
        return faceEmbeddings;
    }

    public void addFaceEmbedding(List<Double> embedding) {
        StudentFaceEmbedding reference = new StudentFaceEmbedding();
        reference.setStudent(this);
        reference.setEmbedding(embedding);
        faceEmbeddings.add(reference);
    }

    public Boolean getConsentGiven() {
        return consentGiven;
    }

    public void setConsentGiven(Boolean consentGiven) {
        this.consentGiven = consentGiven;
    }

    public LocalDateTime getConsentedAt() {
        return consentedAt;
    }

    public void setConsentedAt(LocalDateTime consentedAt) {
        this.consentedAt = consentedAt;
    }

    public User getConsentedBy() {
        return consentedBy;
    }

    public void setConsentedBy(User consentedBy) {
        this.consentedBy = consentedBy;
    }

    public ClassSection getClassSection() {
        return classSection;
    }

    public void setClassSection(ClassSection classSection) {
        this.classSection = classSection;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
