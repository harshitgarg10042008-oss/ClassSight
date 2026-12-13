package com.classsight.controller;

import com.classsight.security.TenantContext;
import com.classsight.service.TwoFactorService;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AdminTwoFactorPolicyController {
    public record RequirementRequest(Boolean required) {}
    private final TwoFactorService twoFactorService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.classsight.service.PlanGuard planGuard;

    private void requireTwoFactorPolicyFeature() {
        if (planGuard != null) planGuard.requireFeature("FT26");
    }

    public AdminTwoFactorPolicyController(TwoFactorService twoFactorService) {
        this.twoFactorService = twoFactorService;
    }

    @GetMapping("/admin/security/2fa-requirement")
    public Map<String, Object> getRequirement() {
        requireTwoFactorPolicyFeature();
        return Map.of("required", twoFactorService.isAdminRequirementEnabled(TenantContext.requireTenantId()));
    }

    @PutMapping("/admin/security/2fa-requirement")
    public ResponseEntity<?> setRequirement(@RequestBody RequirementRequest request) {
        requireTwoFactorPolicyFeature();
        if (request.required() == null) return ResponseEntity.badRequest().body(Map.of("message", "required is required"));
        boolean updated = twoFactorService.setAdminRequirement(TenantContext.requireTenantId(), request.required());
        if (!updated) return ResponseEntity.status(409).body(Map.of(
                "code", "TWO_FACTOR_ENROLLMENT_REQUIRED",
                "message", "Enroll all institution admins before requiring two-factor authentication"));
        return ResponseEntity.ok(Map.of("required", request.required()));
    }
}
