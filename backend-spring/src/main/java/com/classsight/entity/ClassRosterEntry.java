package com.classsight.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "class_roster_entries")
public class ClassRosterEntry extends TenantScopedEntity {

    public enum EntryType { REGULAR, VISITING, LAB_BATCH }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_section_id", nullable = false)
    private ClassSection classSection;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, length = 16)
    private EntryType entryType = EntryType.REGULAR;

    @Column(name = "lab_batch", length = 64)
    private String labBatch;

    @Column(nullable = false)
    private Boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private java.time.LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() { createdAt = java.time.LocalDateTime.now(); }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public ClassSection getClassSection() { return classSection; }
    public void setClassSection(ClassSection v) { classSection = v; }
    public Student getStudent() { return student; }
    public void setStudent(Student v) { student = v; }
    public EntryType getEntryType() { return entryType; }
    public void setEntryType(EntryType v) { entryType = v; }
    public String getLabBatch() { return labBatch; }
    public void setLabBatch(String v) { labBatch = v; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean v) { active = v; }
    public java.time.LocalDateTime getCreatedAt() { return createdAt; }
}
