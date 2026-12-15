package com.classsight.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.SQLRestriction;

@Entity
@Table(name = "students")
@SQLRestriction("deleted_at IS NULL")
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

    @Column(length = 320)
    private String email;

    @Column(length = 64)
    private String branch;

    @Column(name = "year_of_study", length = 16)
    private String yearOfStudy;

    @Column(name = "student_phone", length = 32)
    private String studentPhone;

    @Column(name = "parent_name", length = 160)
    private String parentName;

    @Column(name = "parent_phone", length = 32)
    private String parentPhone;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Column(nullable = false)
    private Boolean active = true;

    @Column(name = "user_id")
    private Long userId;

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

    @Column(name = "face_embedding_sha256", length = 64)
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

    // B3 part 2: authoritative consent lifecycle columns (V28). Legacy
    // consent_given/consented_at/consented_by are kept for compatibility.
    @Column(name = "consent_given_at")
    private LocalDateTime consentGivenAt;

    @Column(name = "consent_version", length = 64)
    private String consentVersion;

    @Column(name = "consent_withdrawn_at")
    private LocalDateTime consentWithdrawnAt;

    @Column(name = "guardian_consent_recorded", nullable = false)
    private Boolean guardianConsentRecorded = false;

    @Column(name = "guardian_consent_recorded_at")
    private LocalDateTime guardianConsentRecordedAt;

    @ManyToOne
    @JoinColumn(name = "class_section_id", nullable = false)
    private ClassSection classSection;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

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

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getBranch() { return branch; }
    public void setBranch(String v) { branch = v; }
    public String getYearOfStudy() { return yearOfStudy; }
    public void setYearOfStudy(String v) { yearOfStudy = v; }
    public String getStudentPhone() { return studentPhone; }
    public void setStudentPhone(String v) { studentPhone = v; }
    public String getParentName() { return parentName; }
    public void setParentName(String v) { parentName = v; }
    public String getParentPhone() { return parentPhone; }
    public void setParentPhone(String v) { parentPhone = v; }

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

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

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

    /**
     * Active consent = consent flag set AND not withdrawn. Recognition gallery
     * building and biometric writes must treat a withdrawn student as having no
     * usable face data.
     */
    public boolean hasActiveConsent() {
        return Boolean.TRUE.equals(consentGiven) && consentWithdrawnAt == null;
    }

    public LocalDateTime getConsentGivenAt() { return consentGivenAt; }
    public void setConsentGivenAt(LocalDateTime consentGivenAt) { this.consentGivenAt = consentGivenAt; }

    public String getConsentVersion() { return consentVersion; }
    public void setConsentVersion(String consentVersion) { this.consentVersion = consentVersion; }

    public LocalDateTime getConsentWithdrawnAt() { return consentWithdrawnAt; }
    public void setConsentWithdrawnAt(LocalDateTime consentWithdrawnAt) { this.consentWithdrawnAt = consentWithdrawnAt; }

    public Boolean getGuardianConsentRecorded() { return guardianConsentRecorded; }
    public void setGuardianConsentRecorded(Boolean guardianConsentRecorded) { this.guardianConsentRecorded = guardianConsentRecorded; }

    public LocalDateTime getGuardianConsentRecordedAt() { return guardianConsentRecordedAt; }
    public void setGuardianConsentRecordedAt(LocalDateTime guardianConsentRecordedAt) { this.guardianConsentRecordedAt = guardianConsentRecordedAt; }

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

    public LocalDateTime getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(LocalDateTime deletedAt) {
        this.deletedAt = deletedAt;
    }
}
