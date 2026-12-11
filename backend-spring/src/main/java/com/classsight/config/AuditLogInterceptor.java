package com.classsight.config;

import com.classsight.security.ClientIpResolver;
import com.classsight.security.TenantContext;
import com.classsight.service.AuditLogService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class AuditLogInterceptor implements HandlerInterceptor {
    private static final Logger log = LoggerFactory.getLogger(AuditLogInterceptor.class);
    private final AuditLogService audit;
    private final ClientIpResolver ipResolver;

    public AuditLogInterceptor(AuditLogService audit, ClientIpResolver ipResolver) {
        this.audit = audit;
        this.ipResolver = ipResolver;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception exception) {
        String path = request.getRequestURI();
        if (!path.startsWith("/admin/") || path.startsWith("/admin/audit-log")) return;
        String method = request.getMethod();
        boolean export = "GET".equals(method) && path.matches("/admin/students/[0-9]+/export");
        boolean mutation = "POST".equals(method) || "PUT".equals(method)
                || "PATCH".equals(method) || "DELETE".equals(method);
        if ((!mutation && !export) || response.getStatus() < 200 || response.getStatus() >= 400) return;

        Long tenantId = TenantContext.getCurrentTenantId();
        String[] parts = path.split("/");
        String entityType = parts.length > 2 ? parts[2] : "admin";
        Long entityId = null;
        for (int i = 3; i < parts.length; i++) {
            try {
                entityId = Long.valueOf(parts[i]);
                break;
            } catch (NumberFormatException ignored) {
                // Only numeric resource IDs are retained.
            }
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("method", method);
        summary.put("route", "/admin/" + entityType + (entityId == null ? "" : "/{id}"));
        summary.put("status", response.getStatus());
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String username = authentication == null ? null : authentication.getName();
        try {
            audit.recordRequest(tenantId, username, "ADMIN_" + method + "_" + entityType.toUpperCase(),
                    entityType, entityId, summary, ipResolver.resolve(request));
        } catch (Exception e) {
            log.error("Failed to append admin audit record (route={}, status={})", entityType, response.getStatus(), e);
        }
    }
}
