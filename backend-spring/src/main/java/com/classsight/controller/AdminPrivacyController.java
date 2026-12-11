package com.classsight.controller;

import com.classsight.entity.PurgeReport;
import com.classsight.service.PrivacyRetentionService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/admin/privacy")
public class AdminPrivacyController {
    private final PrivacyRetentionService retentionService;

    public AdminPrivacyController(PrivacyRetentionService retentionService) {
        this.retentionService = retentionService;
    }

    /**
     * Runs the retention sweep. ?dryRun=true reports what WOULD be deleted
     * (storage objects counted, DB references untouched) and still writes a
     * purge_reports row flagged dry_run. Without an active tenant context the
     * sweep covers every ACTIVE tenant; under a tenant admin's context it is
     * limited to that tenant.
     */
    @PostMapping("/retention/run")
    public ResponseEntity<Map<String, Object>> runRetention(
            @RequestParam(name = "dryRun", defaultValue = "false") boolean dryRun) {
        List<PurgeReport> reports = retentionService.runRetention(dryRun);
        int storageDeleted = reports.stream().mapToInt(PurgeReport::getStorageDeleted).sum();
        int rowsCleared = reports.stream().mapToInt(PurgeReport::getRowsCleared).sum();
        int photos = reports.stream().mapToInt(PurgeReport::getPhotosDeleted).sum();
        int errors = reports.stream().mapToInt(PurgeReport::getErrors).sum();
        return ResponseEntity.ok(Map.of(
                "dryRun", dryRun,
                "tenantsProcessed", reports.size(),
                "photosFound", photos,
                "storageDeleted", storageDeleted,
                "rowsCleared", rowsCleared,
                "errors", errors,
                "defaultRetentionDays", retentionService.retentionDays(),
                "reports", reports.stream().map(r -> Map.of(
                        "tenantId", r.getTenantId(),
                        "ranAt", r.getRanAt() != null ? r.getRanAt().toString() : "",
                        "dryRun", r.isDryRun(),
                        "sessionsScanned", r.getSessionsScanned(),
                        "photosDeleted", r.getPhotosDeleted(),
                        "rowsCleared", r.getRowsCleared(),
                        "storageDeleted", r.getStorageDeleted(),
                        "errors", r.getErrors())).toList()));
    }
}
