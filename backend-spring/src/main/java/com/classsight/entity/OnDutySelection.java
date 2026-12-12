package com.classsight.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "on_duty_selections")
public class OnDutySelection extends TenantScopedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false)
    private Long eventId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "teacher_id", nullable = false)
    private User teacher;

    @Column(name = "quota_limit", nullable = false)
    private Integer quotaLimit = 0;

    @Column(name = "removed_at")
    private java.time.LocalDateTime removedAt;

    @Column(name = "removed_by")
    private Long removedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private java.time.LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() { createdAt = java.time.LocalDateTime.now(); }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getEventId() { return eventId; }
    public void setEventId(Long v) { eventId = v; }
    public Student getStudent() { return student; }
    public void setStudent(Student v) { student = v; }
    public User getTeacher() { return teacher; }
    public void setTeacher(User v) { teacher = v; }
    public Integer getQuotaLimit() { return quotaLimit; }
    public void setQuotaLimit(Integer v) { quotaLimit = v; }
    public java.time.LocalDateTime getRemovedAt() { return removedAt; }
    public void setRemovedAt(java.time.LocalDateTime v) { removedAt = v; }
    public Long getRemovedBy() { return removedBy; }
    public void setRemovedBy(Long v) { removedBy = v; }
    public java.time.LocalDateTime getCreatedAt() { return createdAt; }
}
