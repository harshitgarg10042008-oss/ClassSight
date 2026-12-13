package com.classsight.controller;

import com.classsight.security.TenantContext;
import com.classsight.service.WebhookDeliveryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/admin/webhooks")
public class AdminWebhookController {
    private final WebhookDeliveryService webhooks;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.classsight.service.PlanGuard planGuard;

    @ModelAttribute
    public void requireWebhookFeature() {
        if (planGuard != null) planGuard.requireFeature("FT25");
    }

    public AdminWebhookController(WebhookDeliveryService webhooks) {
        this.webhooks = webhooks;
    }

    @PostMapping
    public ResponseEntity<?> create(@Valid @RequestBody CreateWebhook body) {
        WebhookDeliveryService.CreatedWebhook result = webhooks.create(
                TenantContext.requireTenantId(), body.name(), body.url(), body.events());
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "id", result.id(), "secret", result.secret(), "message", "Store this signing secret now; it will not be shown again."));
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return webhooks.list(TenantContext.requireTenantId());
    }

    @PatchMapping("/{id}")
    public ResponseEntity<?> update(@PathVariable Long id, @RequestBody UpdateWebhook body) {
        webhooks.update(TenantContext.requireTenantId(), id,
                body.url(), body.events(), body.active());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/rotate-secret")
    public Map<String, Object> rotateSecret(@PathVariable Long id) {
        return Map.of("secret", webhooks.rotateSecret(TenantContext.requireTenantId(), id),
                "message", "Store this signing secret now; it will not be shown again.");
    }

    @PostMapping("/{id}/ping")
    public ResponseEntity<?> ping(@PathVariable Long id) {
        return ResponseEntity.accepted().body(Map.of(
                "deliveryId", webhooks.ping(TenantContext.requireTenantId(), id), "status", "PENDING"));
    }

    @GetMapping("/{id}/deliveries")
    public List<Map<String, Object>> deliveries(@PathVariable Long id) {
        return webhooks.deliveries(TenantContext.requireTenantId(), id);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        webhooks.delete(TenantContext.requireTenantId(), id);
        return ResponseEntity.noContent().build();
    }

    public record CreateWebhook(@NotBlank String name, @NotBlank String url, @NotEmpty List<String> events) {}
    public record UpdateWebhook(String url, List<String> events, Boolean active) {}
}
