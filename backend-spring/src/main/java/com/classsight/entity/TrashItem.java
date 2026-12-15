package com.classsight.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Platform-owner trash entry. Platform-level table (tenant_id is informational
 * only — the id of the tenant the deleted item belonged to, if any).
 * Status: TRASHED -> RESTORED | PURGED.
 */
@Entity
@Table(name = "trash_items")
public class TrashItem {

    public enum EntityType { INSTITUTION, USER, STUDENT, ATTENDANCE, PILOT, PAYMENT }
    public enum Status { TRASHED, RESTORED, PURGED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "entity_type", nullable = false, length = 32)
    private String entityType;

    @Column(name = "entity_id", nullable = false)
    private Long entityId;

    @Column(name = "group_key", length = 64)
    private String groupKey;

    @Column(name = "display_name", length = 255)
    private String displayName;

    @Column(name = "tenant_id")
    private Long tenantId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> counts = Map.of();

    @Column(name = "deleted_by")
    private Long deletedBy;

    @Column(name = "deleted_at", nullable = false)
    private LocalDateTime deletedAt;

    @Column(name = "purge_after", nullable = false)
    private LocalDateTime purgeAfter;

    @Column(nullable = false, length = 16)
    private String status = "TRASHED";

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getEntityType() { return entityType; }
    public void setEntityType(String v) { entityType = v; }
    public Long getEntityId() { return entityId; }
    public void setEntityId(Long v) { entityId = v; }
    public String getGroupKey() { return groupKey; }
    public void setGroupKey(String v) { groupKey = v; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String v) { displayName = v; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long v) { tenantId = v; }
    public Map<String, Object> getCounts() { return counts; }
    public void setCounts(Map<String, Object> v) { counts = v; }
    public Long getDeletedBy() { return deletedBy; }
    public void setDeletedBy(Long v) { deletedBy = v; }
    public LocalDateTime getDeletedAt() { return deletedAt; }
    public void setDeletedAt(LocalDateTime v) { deletedAt = v; }
    public LocalDateTime getPurgeAfter() { return purgeAfter; }
    public void setPurgeAfter(LocalDateTime v) { purgeAfter = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
}
