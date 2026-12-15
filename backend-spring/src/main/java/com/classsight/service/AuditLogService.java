package com.classsight.service;

import com.classsight.entity.AuditLog;
import com.classsight.repository.AuditLogRepository;
import com.classsight.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditLogService {
    private final AuditLogRepository repository;
    private final UserRepository users;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @PersistenceContext
    private EntityManager em;

    public AuditLogService(AuditLogRepository repository, UserRepository users) {
        this.repository = repository;
        this.users = users;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(Long tenantId, Long actorUserId, String action, String entityType,
                       Long entityId, Map<String, Object> summary, String ip) {
        Map<String, Object> safeSummary = new java.util.LinkedHashMap<>();
        if (summary != null) {
            summary.forEach((k, v) -> {
                if (k != null && v != null) safeSummary.put(k, v);
            });
        }
        if (tenantId == null) {
            // Platform-level audit rows (e.g. PLATFORM_OWNER) have NULL tenant_id;
            // persist natively to avoid TenantEntityListener requiring a tenant context.
            String json;
            try {
                json = objectMapper.writeValueAsString(safeSummary);
            } catch (Exception e) {
                json = "{}";
            }
            em.createNativeQuery("""
                    INSERT INTO public.audit_log (tenant_id, actor_user_id, action, entity_type, entity_id, summary, ip, ts)
                    VALUES (NULL, ?, ?, ?, ?, CAST(? AS jsonb), ?, now())
                    """)
                    .setParameter(1, actorUserId)
                    .setParameter(2, action)
                    .setParameter(3, entityType)
                    .setParameter(4, entityId)
                    .setParameter(5, json)
                    .setParameter(6, ip)
                    .executeUpdate();
            return;
        }
        AuditLog entry = new AuditLog();
        entry.setTenantId(tenantId);
        entry.setActorUserId(actorUserId);
        entry.setAction(action);
        entry.setEntityType(entityType);
        entry.setEntityId(entityId);
        entry.setSummary(safeSummary);
        entry.setIp(ip);
        repository.save(entry);
    }

    public void recordRequest(Long tenantId, String username, String action, String entityType,
                              Long entityId, Map<String, Object> summary, String ip) {
        Long actorId = username == null ? null : users.findByUsername(username).map(u -> u.getId()).orElse(null);
        record(tenantId, actorId, action, entityType, entityId, summary, ip);
    }
}
