package com.classsight.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "capture_photo_warnings")
public class CapturePhotoWarning extends TenantScopedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "attendance_session_id")
    private Long attendanceSessionId;

    @Column(name = "file_sha256", nullable = false, length = 64)
    private String fileSha256;

    @Column(name = "capture_time")
    private java.time.LocalDateTime captureTime;

    @Column(name = "lecture_time")
    private java.time.LocalDateTime lectureTime;

    @Column(name = "warning_reason", nullable = false, length = 100)
    private String warningReason;

    @Column(nullable = false)
    private Boolean acknowledged = false;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private java.time.LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() { createdAt = java.time.LocalDateTime.now(); }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getAttendanceSessionId() { return attendanceSessionId; }
    public void setAttendanceSessionId(Long v) { attendanceSessionId = v; }
    public String getFileSha256() { return fileSha256; }
    public void setFileSha256(String v) { fileSha256 = v; }
    public java.time.LocalDateTime getCaptureTime() { return captureTime; }
    public void setCaptureTime(java.time.LocalDateTime v) { captureTime = v; }
    public java.time.LocalDateTime getLectureTime() { return lectureTime; }
    public void setLectureTime(java.time.LocalDateTime v) { lectureTime = v; }
    public String getWarningReason() { return warningReason; }
    public void setWarningReason(String v) { warningReason = v; }
    public Boolean getAcknowledged() { return acknowledged; }
    public void setAcknowledged(Boolean v) { acknowledged = v; }
    public Long getCreatedBy() { return createdBy; }
    public void setCreatedBy(Long v) { createdBy = v; }
    public java.time.LocalDateTime getCreatedAt() { return createdAt; }
}
