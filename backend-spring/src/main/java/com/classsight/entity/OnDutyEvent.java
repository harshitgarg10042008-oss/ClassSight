package com.classsight.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "on_duty_events")
public class OnDutyEvent extends TenantScopedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 160)
    private String title;

    @Column(name = "event_date", nullable = false)
    private java.time.LocalDate eventDate;

    @Column(name = "whole_day", nullable = false)
    private Boolean wholeDay = false;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private java.time.LocalDateTime createdAt;

    @Column(name = "removed_at")
    private java.time.LocalDateTime removedAt;

    @Column(name = "removed_by")
    private Long removedBy;

    @PrePersist
    protected void onCreate() { createdAt = java.time.LocalDateTime.now(); }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getTitle() { return title; }
    public void setTitle(String v) { title = v; }
    public java.time.LocalDate getEventDate() { return eventDate; }
    public void setEventDate(java.time.LocalDate v) { eventDate = v; }
    public Boolean getWholeDay() { return wholeDay; }
    public void setWholeDay(Boolean v) { wholeDay = v; }
    public Long getCreatedBy() { return createdBy; }
    public void setCreatedBy(Long v) { createdBy = v; }
    public java.time.LocalDateTime getCreatedAt() { return createdAt; }
    public java.time.LocalDateTime getRemovedAt() { return removedAt; }
    public void setRemovedAt(java.time.LocalDateTime v) { removedAt = v; }
    public Long getRemovedBy() { return removedBy; }
    public void setRemovedBy(Long v) { removedBy = v; }
}
