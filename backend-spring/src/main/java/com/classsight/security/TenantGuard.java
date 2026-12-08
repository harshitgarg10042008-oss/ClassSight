package com.classsight.security;

import com.classsight.exception.ResourceNotFoundException;

import java.util.Objects;

/**
 * Explicit tenant ownership checks for ID lookups and user/entity references.
 * Any mismatch under an active TenantContext raises ResourceNotFoundException (HTTP 404).
 */
public final class TenantGuard {

    private TenantGuard() {}

    public static boolean matchesCurrentTenant(Long entityTenantId) {
        if (!TenantContext.isActive()) {
            return true;
        }
        Long effectiveTenantId = TenantContext.getEffectiveTenantId();
        return effectiveTenantId != null && effectiveTenantId >= 0 && Objects.equals(entityTenantId, effectiveTenantId);
    }

    public static void requireSameTenant(Long entityTenantId, String resourceLabel) {
        if (!matchesCurrentTenant(entityTenantId)) {
            throw new ResourceNotFoundException(resourceLabel + " not found");
        }
    }
}
