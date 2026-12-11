package com.classsight.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.math.BigDecimal;

@Entity
@Table(name = "notification_preferences")
public class NotificationPreference extends TenantScopedEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "low_attendance_threshold", nullable = false, precision = 5, scale = 2)
    private BigDecimal lowAttendanceThreshold = new BigDecimal("75.00");
    @Column(name = "email_enabled", nullable = false)
    private Boolean emailEnabled = true;
    @Column(name = "sms_enabled", nullable = false)
    private Boolean smsEnabled = false;
    @Column(name = "whatsapp_enabled", nullable = false)
    private Boolean whatsappEnabled = false;
    @Column(name = "daily_teacher_summary_enabled", nullable = false)
    private Boolean dailyTeacherSummaryEnabled = true;
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    @PreUpdate
    void updateTimestamp() { updatedAt = LocalDateTime.now(); }

    public Long getId() { return id; }
    public BigDecimal getLowAttendanceThreshold() { return lowAttendanceThreshold; }
    public void setLowAttendanceThreshold(BigDecimal value) { lowAttendanceThreshold = value; }
    public Boolean getEmailEnabled() { return emailEnabled; }
    public void setEmailEnabled(Boolean value) { emailEnabled = value; }
    public Boolean getSmsEnabled() { return smsEnabled; }
    public void setSmsEnabled(Boolean value) { smsEnabled = value; }
    public Boolean getWhatsappEnabled() { return whatsappEnabled; }
    public void setWhatsappEnabled(Boolean value) { whatsappEnabled = value; }
    public Boolean getDailyTeacherSummaryEnabled() { return dailyTeacherSummaryEnabled; }
    public void setDailyTeacherSummaryEnabled(Boolean value) { dailyTeacherSummaryEnabled = value; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
