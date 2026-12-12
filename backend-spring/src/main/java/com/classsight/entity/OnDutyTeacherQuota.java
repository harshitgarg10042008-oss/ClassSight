package com.classsight.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "on_duty_teacher_quotas")
@IdClass(OnDutyTeacherQuota.Pk.class)
public class OnDutyTeacherQuota {

    @Id
    @Column(name = "event_id")
    private Long eventId;

    @Id
    @Column(name = "teacher_id")
    private Long teacherId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private Long tenantId;

    @Column(nullable = false)
    private Integer quota = 0;

    public Long getEventId() { return eventId; }
    public void setEventId(Long v) { eventId = v; }
    public Long getTeacherId() { return teacherId; }
    public void setTeacherId(Long v) { teacherId = v; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long v) { tenantId = v; }
    public Integer getQuota() { return quota; }
    public void setQuota(Integer v) { quota = v; }

    public static class Pk implements java.io.Serializable {
        private Long eventId;
        private Long teacherId;
        public Pk() {}
        public Pk(Long e, Long t) { eventId = e; teacherId = t; }
        @Override public boolean equals(Object o) {
            if (!(o instanceof Pk p)) return false;
            return java.util.Objects.equals(eventId, p.eventId) && java.util.Objects.equals(teacherId, p.teacherId);
        }
        @Override public int hashCode() { return java.util.Objects.hash(eventId, teacherId); }
    }
}
