package com.classsight.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;
import org.hibernate.annotations.SQLRestriction;


@Entity
@Table(name = "attendance_sessions")
@SQLRestriction("deleted_at IS NULL")
public class AttendanceSession extends TenantScopedEntity {

    public enum SessionType {
        ATTENDANCE, TEST
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "faculty_id", nullable = false)
    private User faculty;

    @ManyToOne
    @JoinColumn(name = "room_id", nullable = false)
    private Room room;

    @ManyToOne
    @JoinColumn(name = "camera_id", nullable = false)
    private Camera camera;

    @ManyToOne
    @JoinColumn(name = "subject_id", nullable = false)
    private Subject subject;

    @ManyToOne
    @JoinColumn(name = "class_section_id", nullable = false)
    private ClassSection classSection;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SessionStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "session_type", nullable = false, length = 20)
    private SessionType sessionType = SessionType.ATTENDANCE;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "ended_at")
    private LocalDateTime endedAt;

    @Column(name = "captured_photo_path", length = 1024)
    private String capturedPhotoPath;

    @Column(name = "captured_photo_paths", columnDefinition = "text")
    private String capturedPhotoPaths;

    @Column(name = "capture_fingerprint", length = 64)
    private String captureFingerprint;

    @Column(name = "file_sha256", length = 64)
    private String fileSha256;

    @Column(name = "blur_score")
    private Double blurScore;

    @Column(name = "brightness_mean")
    private Double brightnessMean;

    @Column(name = "liveness_score")
    private Double livenessScore;

    @Column(name = "quality_passed")
    private Boolean qualityPassed;

    @Column(name = "quality_warning", length = 2000)
    private String qualityWarning;

    @OneToMany(mappedBy = "session", cascade = CascadeType.ALL, orphanRemoval = true)
    private Set<AttendanceRecord> attendanceRecords = new HashSet<>();

    /** Nullable link to the timetable class session (added in V7). Null for legacy sessions. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_session_id")
    @JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
    private ClassSession classSession;

    @Column(name = "capture_phase", length = 50)
    private String capturePhase = "SINGLE";

    @Column(name = "recognition_diagnostics", columnDefinition = "text")
    private String recognitionDiagnostics;

    @Column(name = "recognition_timings", columnDefinition = "text")
    private String recognitionTimings;

    @Column(name = "unknown_faces_reviewed", nullable = false)
    private boolean unknownFacesReviewed = false;

    @Column(name = "finalized_by")
    private Long finalizedBy;

    @Column(name = "finalized_at")
    private LocalDateTime finalizedAt;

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

    public enum SessionStatus {
        OPEN,
        CAPTURED,
        PROCESSING,
        REVIEW_REQUIRED,
        FINALIZED,
        FAILED,
        CANCELLED
    }

    // Getters and Setters
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public User getFaculty() {
        return faculty;
    }

    public void setFaculty(User faculty) {
        this.faculty = faculty;
    }

    public Room getRoom() {
        return room;
    }

    public void setRoom(Room room) {
        this.room = room;
    }

    public Camera getCamera() {
        return camera;
    }

    public void setCamera(Camera camera) {
        this.camera = camera;
    }

    public Subject getSubject() {
        return subject;
    }

    public void setSubject(Subject subject) {
        this.subject = subject;
    }

    public ClassSection getClassSection() {
        return classSection;
    }

    public void setClassSection(ClassSection classSection) {
        this.classSection = classSection;
    }

    public SessionStatus getStatus() {
        return status;
    }

    public void setStatus(SessionStatus status) {
        this.status = status;
    }

    public SessionType getSessionType() {
        return sessionType;
    }

    public void setSessionType(SessionType sessionType) {
        this.sessionType = sessionType;
    }

    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(LocalDateTime startedAt) {
        this.startedAt = startedAt;
    }

    public LocalDateTime getEndedAt() {
        return endedAt;
    }

    public void setEndedAt(LocalDateTime endedAt) {
        this.endedAt = endedAt;
    }

    public String getCaptureFingerprint() {
        return captureFingerprint;
    }

    public void setCaptureFingerprint(String captureFingerprint) {
        this.captureFingerprint = captureFingerprint;
    }

    public String getFileSha256() { return fileSha256; }
    public void setFileSha256(String fileSha256) { this.fileSha256 = fileSha256; }

    public String getCapturedPhotoPath() {
        return capturedPhotoPath;
    }

    public void setCapturedPhotoPath(String capturedPhotoPath) {
        this.capturedPhotoPath = capturedPhotoPath;
    }

    public String getCapturedPhotoPaths() { return capturedPhotoPaths; }
    public void setCapturedPhotoPaths(String capturedPhotoPaths) { this.capturedPhotoPaths = capturedPhotoPaths; }

    public Double getBlurScore() {
        return blurScore;
    }

    public void setBlurScore(Double blurScore) {
        this.blurScore = blurScore;
    }

    public Double getBrightnessMean() {
        return brightnessMean;
    }

    public void setBrightnessMean(Double brightnessMean) {
        this.brightnessMean = brightnessMean;
    }

    public Double getLivenessScore() {
        return livenessScore;
    }

    public void setLivenessScore(Double livenessScore) {
        this.livenessScore = livenessScore;
    }

    public Boolean getQualityPassed() {
        return qualityPassed;
    }

    public void setQualityPassed(Boolean qualityPassed) {
        this.qualityPassed = qualityPassed;
    }

    public String getQualityWarning() {
        return qualityWarning;
    }

    public void setQualityWarning(String qualityWarning) {
        this.qualityWarning = qualityWarning;
    }

    public Set<AttendanceRecord> getAttendanceRecords() {
        return attendanceRecords;
    }

    public void setAttendanceRecords(Set<AttendanceRecord> attendanceRecords) {
        this.attendanceRecords = attendanceRecords;
    }

    public boolean isUnknownFacesReviewed() { return unknownFacesReviewed; }

    public void setUnknownFacesReviewed(boolean unknownFacesReviewed) { this.unknownFacesReviewed = unknownFacesReviewed; }

    public Long getFinalizedBy() { return finalizedBy; }
    public void setFinalizedBy(Long finalizedBy) { this.finalizedBy = finalizedBy; }
    public LocalDateTime getFinalizedAt() { return finalizedAt; }
    public void setFinalizedAt(LocalDateTime finalizedAt) { this.finalizedAt = finalizedAt; }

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

    public ClassSession getClassSession() {
        return classSession;
    }

    public void setClassSession(ClassSession classSession) {
        this.classSession = classSession;
    }

    public String getCapturePhase() {
        return capturePhase != null ? capturePhase : "SINGLE";
    }

    public void setCapturePhase(String capturePhase) {
        this.capturePhase = capturePhase;
    }

    public String getRecognitionDiagnostics() {
        return recognitionDiagnostics;
    }

    public void setRecognitionDiagnostics(String recognitionDiagnostics) {
        this.recognitionDiagnostics = recognitionDiagnostics;
    }

    public String getRecognitionTimings() {
        return recognitionTimings;
    }

    public void setRecognitionTimings(String recognitionTimings) {
        this.recognitionTimings = recognitionTimings;
    }
}
