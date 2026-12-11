package com.classsight.service;

import com.classsight.entity.AuditLog;
import com.classsight.repository.AuditLogRepository;
import com.classsight.repository.UserRepository;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditLogService {
    private final AuditLogRepository repository;
    private final UserRepository users;

    public AuditLogService(AuditLogRepository repository, UserRepository users) {
        this.repository = repository;
        this.users = users;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(Long tenantId, Long actorUserId, String action, String entityType,
                       Long entityId, Map<String, Object> summary, String ip) {
        if (tenantId == null) return;
        AuditLog entry = new AuditLog();
        entry.setTenantId(tenantId);
        entry.setActorUserId(actorUserId);
        entry.setAction(action);
        entry.setEntityType(entityType);
        entry.setEntityId(entityId);
        entry.setSummary(summary == null ? Map.of() : Map.copyOf(summary));
        entry.setIp(ip);
        repository.save(entry);
    }

    public void recordRequest(Long tenantId, String username, String action, String entityType,
                              Long entityId, Map<String, Object> summary, String ip) {
        Long actorId = username == null ? null : users.findByUsername(username).map(u -> u.getId()).orElse(null);
        record(tenantId, actorId, action, entityType, entityId, summary, ip);
    }
}
