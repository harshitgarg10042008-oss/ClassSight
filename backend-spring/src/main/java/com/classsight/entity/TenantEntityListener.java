package com.classsight.entity;

import com.classsight.exception.ResourceNotFoundException;
import com.classsight.security.TenantContext;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;

import java.util.Objects;

public class TenantEntityListener {

    @PrePersist
    public void assignTenantOnInsert(Object target) {
        if (!(target instanceof TenantScopedEntity scoped)) {
            return;
        }
        if (scoped.getTenantId() == null) {
            if (!TenantContext.isActive()) {
                throw new IllegalStateException("Cannot persist tenant-scoped entity without an active TenantContext: " + target.getClass().getSimpleName());
            }
            Long effective = TenantContext.getEffectiveTenantId();
            if (effective == null || effective < 0) {
                throw new ResourceNotFoundException("Tenant context required");
            }
            scoped.setTenantId(effective);
        } else if (TenantContext.isActive()) {
            Long effective = TenantContext.getEffectiveTenantId();
            if (!Objects.equals(scoped.getTenantId(), effective)) {
                throw new ResourceNotFoundException("Resource not found");
            }
        }
    }

    @PreUpdate
    public void verifyTenantOnUpdate(Object target) {
        if (!(target instanceof TenantScopedEntity scoped)) {
            return;
        }
        if (TenantContext.isActive()) {
            Long effective = TenantContext.getEffectiveTenantId();
            if (!Objects.equals(scoped.getTenantId(), effective)) {
                throw new ResourceNotFoundException("Resource not found");
            }
        }
    }
}
