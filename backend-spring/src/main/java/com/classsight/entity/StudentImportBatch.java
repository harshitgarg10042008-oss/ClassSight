package com.classsight.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "student_import_batches")
public class StudentImportBatch extends TenantScopedEntity {

    public enum Status { COMMITTED, UNDONE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "actor_username", nullable = false, length = 120)
    private String actorUsername;

    @Column(length = 255)
    private String filename;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status = Status.COMMITTED;

    @Column(name = "created_student_ids", columnDefinition = "text", nullable = false)
    private String createdStudentIds = "";

    @Column(name = "created_roster_entry_ids", columnDefinition = "text", nullable = false)
    private String createdRosterEntryIds = "";

    @Column(name = "row_count", nullable = false)
    private Integer rowCount = 0;

    @Column(name = "created_at", nullable = false, updatable = false)
    private java.time.LocalDateTime createdAt;

    @Column(name = "undone_at")
    private java.time.LocalDateTime undoneAt;

    @PrePersist
    protected void onCreate() { createdAt = java.time.LocalDateTime.now(); }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getActorUsername() { return actorUsername; }
    public void setActorUsername(String v) { actorUsername = v; }
    public String getFilename() { return filename; }
    public void setFilename(String v) { filename = v; }
    public Status getStatus() { return status; }
    public void setStatus(Status v) { status = v; }
    public String getCreatedStudentIds() { return createdStudentIds; }
    public void setCreatedStudentIds(String v) { createdStudentIds = v; }
    public String getCreatedRosterEntryIds() { return createdRosterEntryIds; }
    public void setCreatedRosterEntryIds(String v) { createdRosterEntryIds = v; }
    public Integer getRowCount() { return rowCount; }
    public void setRowCount(Integer v) { rowCount = v; }
    public java.time.LocalDateTime getCreatedAt() { return createdAt; }
    public java.time.LocalDateTime getUndoneAt() { return undoneAt; }
    public void setUndoneAt(java.time.LocalDateTime v) { undoneAt = v; }
}
