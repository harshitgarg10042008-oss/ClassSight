package com.classsight.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "on_duty_session_choices")
@IdClass(OnDutySessionChoice.Pk.class)
public class OnDutySessionChoice {

    @Id
    @Column(name = "event_id")
    private Long eventId;

    @Id
    @Column(name = "class_session_id")
    private Long classSessionId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private Long tenantId;

    public Long getEventId() { return eventId; }
    public void setEventId(Long v) { eventId = v; }
    public Long getClassSessionId() { return classSessionId; }
    public void setClassSessionId(Long v) { classSessionId = v; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long v) { tenantId = v; }

    public static class Pk implements java.io.Serializable {
        private Long eventId;
        private Long classSessionId;
        public Pk() {}
        public Pk(Long e, Long s) { eventId = e; classSessionId = s; }
        @Override public boolean equals(Object o) {
            if (!(o instanceof Pk p)) return false;
            return java.util.Objects.equals(eventId, p.eventId) && java.util.Objects.equals(classSessionId, p.classSessionId);
        }
        @Override public int hashCode() { return java.util.Objects.hash(eventId, classSessionId); }
    }
}
