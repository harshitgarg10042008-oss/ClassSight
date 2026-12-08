package com.classsight.security;

import java.util.function.Supplier;

/**
 * Thread-local holder for the active request/job tenant context.
 * When active with a null tenantId (e.g. PLATFORM_OWNER), getEffectiveTenantId()
 * returns -1L so tenant-scoped queries match zero rows (no implicit cross-tenant bypass).
 */
public final class TenantContext {

    public static final long NO_TENANT_SENTINEL = -1L;

    private record State(Long tenantId, String role) {}

    private static final ThreadLocal<State> CONTEXT = new ThreadLocal<>();

    private TenantContext() {}

    public static void set(Long tenantId, String role) {
        CONTEXT.set(new State(tenantId, role));
    }

    public static void clear() {
        CONTEXT.remove();
    }

    public static boolean isActive() {
        return CONTEXT.get() != null;
    }

    public static Long getCurrentTenantId() {
        State state = CONTEXT.get();
        return state == null ? null : state.tenantId();
    }

    public static String getCurrentRole() {
        State state = CONTEXT.get();
        return state == null ? null : state.role();
    }

    /**
     * Returns the tenantId when active, or NO_TENANT_SENTINEL (-1L) if active without a tenant
     * (PLATFORM_OWNER). Returns null only when TenantContext is not active.
     */
    public static Long getEffectiveTenantId() {
        State state = CONTEXT.get();
        if (state == null) {
            return null;
        }
        return state.tenantId() != null ? state.tenantId() : NO_TENANT_SENTINEL;
    }

    public static Long requireTenantId() {
        Long tenantId = getCurrentTenantId();
        if (tenantId == null) {
            throw new IllegalStateException("Tenant context does not have a bound tenant_id");
        }
        return tenantId;
    }

    public static void runWithTenant(Long tenantId, Runnable action) {
        State previous = CONTEXT.get();
        try {
            CONTEXT.set(new State(tenantId, null));
            action.run();
        } finally {
            if (previous == null) {
                CONTEXT.remove();
            } else {
                CONTEXT.set(previous);
            }
        }
    }

    public static <T> T callWithTenant(Long tenantId, Supplier<T> action) {
        State previous = CONTEXT.get();
        try {
            CONTEXT.set(new State(tenantId, null));
            return action.get();
        } finally {
            if (previous == null) {
                CONTEXT.remove();
            } else {
                CONTEXT.set(previous);
            }
        }
    }
}
