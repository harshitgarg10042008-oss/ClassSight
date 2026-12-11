package com.classsight.controller;

import com.classsight.entity.NotificationPreference;
import com.classsight.repository.NotificationPreferenceRepository;
import com.classsight.security.TenantContext;
import com.classsight.service.PlanGuard;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AdminNotificationPreferencesController {
    public record PreferenceRequest(
            @DecimalMin("0.0") @DecimalMax("100.0") BigDecimal lowAttendanceThreshold,
            Boolean emailEnabled, Boolean smsEnabled, Boolean whatsappEnabled,
            Boolean dailyTeacherSummaryEnabled) {}

    private final NotificationPreferenceRepository preferences;
    private final PlanGuard planGuard;

    public AdminNotificationPreferencesController(NotificationPreferenceRepository preferences, PlanGuard planGuard) {
        this.preferences = preferences;
        this.planGuard = planGuard;
    }

    @GetMapping("/admin/notification-preferences")
    public Map<String, Object> get() {
        planGuard.requireFeature("FT12");
        return response(requirePreferences());
    }

    @PutMapping("/admin/notification-preferences")
    public ResponseEntity<Map<String, Object>> update(@Valid @RequestBody PreferenceRequest request) {
        planGuard.requireFeature("FT12");
        NotificationPreference preference = requirePreferences();
        if (request.lowAttendanceThreshold() != null) preference.setLowAttendanceThreshold(request.lowAttendanceThreshold());
        if (request.emailEnabled() != null) preference.setEmailEnabled(request.emailEnabled());
        if (request.smsEnabled() != null) preference.setSmsEnabled(request.smsEnabled());
        if (request.whatsappEnabled() != null) preference.setWhatsappEnabled(request.whatsappEnabled());
        if (request.dailyTeacherSummaryEnabled() != null) preference.setDailyTeacherSummaryEnabled(request.dailyTeacherSummaryEnabled());
        return ResponseEntity.ok(response(preferences.save(preference)));
    }

    private NotificationPreference requirePreferences() {
        Long tenantId = TenantContext.requireTenantId();
        return preferences.findByTenantId(tenantId).orElseGet(() -> {
            NotificationPreference preference = new NotificationPreference();
            preference.setTenantId(tenantId);
            return preferences.save(preference);
        });
    }

    private Map<String, Object> response(NotificationPreference p) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("lowAttendanceThreshold", p.getLowAttendanceThreshold());
        result.put("emailEnabled", p.getEmailEnabled());
        result.put("smsEnabled", p.getSmsEnabled());
        result.put("whatsappEnabled", p.getWhatsappEnabled());
        result.put("dailyTeacherSummaryEnabled", p.getDailyTeacherSummaryEnabled());
        result.put("stubChannels", Map.of("sms", "Not sent in this version", "whatsapp", "Not sent in this version"));
        return result;
    }
}
