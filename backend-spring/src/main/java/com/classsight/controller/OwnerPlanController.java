package com.classsight.controller;

import com.classsight.entity.User;
import com.classsight.repository.TenantRepository;
import com.classsight.repository.UserRepository;
import com.classsight.security.TenantContext;
import com.classsight.service.PlanService;
import com.classsight.security.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/owner/tenants/{tenantId}/plan")
public class OwnerPlanController {
    public record PlanChangeRequest(@NotBlank String planKey, @NotBlank String status, String reason) {}

    private final TenantRepository tenants;
    private final UserRepository users;
    private final PlanService plans;
    private final ClientIpResolver ipResolver;

    public OwnerPlanController(TenantRepository tenants, UserRepository users, PlanService plans,
                               ClientIpResolver ipResolver) {
        this.tenants = tenants;
        this.users = users;
        this.plans = plans;
        this.ipResolver = ipResolver;
    }

    @GetMapping
    public ResponseEntity<?> getPlan(@PathVariable Long tenantId) {
        return tenants.findById(tenantId).map(tenant -> ResponseEntity.ok(Map.of(
                "tenantId", tenantId, "tenantName", tenant.getName(), "planKey", tenant.getPlanKey())))
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping
    public ResponseEntity<?> changePlan(@PathVariable Long tenantId, @Valid @RequestBody PlanChangeRequest request,
                                        Authentication authentication, HttpServletRequest servletRequest) {
        var tenant = tenants.findById(tenantId).orElse(null);
        if (tenant == null) return ResponseEntity.notFound().build();
        Long resolvedActorId = null;
        if (authentication != null && authentication.getPrincipal() instanceof org.springframework.security.core.userdetails.UserDetails details) {
            resolvedActorId = users.findByUsername(details.getUsername()).map(User::getId).orElse(null);
        }
        Long actorId = resolvedActorId;
        TenantContext.runWithTenant(tenantId, () -> plans.changePlan(
                tenantId, request.planKey(), request.status(), actorId, request.reason(),
                ipResolver.resolve(servletRequest)));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tenantId", tenantId);
        result.put("planKey", request.planKey());
        result.put("status", request.status());
        result.put("paymentTaken", false);
        return ResponseEntity.ok(result);
    }
}
