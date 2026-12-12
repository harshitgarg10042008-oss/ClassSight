package com.classsight.controller;

import com.classsight.dto.ErpSessionRequest;
import com.classsight.entity.ErpSyncAudit;
import com.classsight.entity.ErpSyncRecord;
import com.classsight.exception.ResourceNotFoundException;
import com.classsight.repository.AttendanceSessionRepository;
import com.classsight.service.ErpProvider;
import com.classsight.service.ErpSyncService;
import com.classsight.service.LocalCsvErpProvider;
import com.classsight.service.MockErpProvider;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Path;
import java.security.Principal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/admin/erp")
public class AdminErpController {
    private final LocalCsvErpProvider provider;
    private final ErpSyncService syncService;
    private final AttendanceSessionRepository sessionRepository;
    private final com.classsight.service.ErpGridService gridService;

    public AdminErpController(LocalCsvErpProvider provider, ErpSyncService syncService,
                              AttendanceSessionRepository sessionRepository,
                              com.classsight.service.ErpGridService gridService) {
        this.provider = provider;
        this.syncService = syncService;
        this.sessionRepository = sessionRepository;
        this.gridService = gridService;
    }

    /**
     * GET /admin/erp/grid?classSectionId=&subjectId=&from=YYYY-MM-DD&to=YYYY-MM-DD&format=csv|xlsx
     * One row per student, one column per lecture in timetable order.
     */
    @GetMapping("/grid")
    public org.springframework.http.ResponseEntity<byte[]> grid(
            @RequestParam Long classSectionId,
            @RequestParam(required = false) Long subjectId,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to,
            @RequestParam(defaultValue = "csv") String format) {
        var grid = gridService.build(classSectionId, subjectId, from, to);
        if ("xlsx".equalsIgnoreCase(format)) {
            return org.springframework.http.ResponseEntity.ok()
                    .header("Content-Type", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                    .header("Content-Disposition", "attachment; filename=\"attendance-grid.xlsx\"")
                    .body(grid.xlsx());
        }
        return org.springframework.http.ResponseEntity.ok()
                .header("Content-Type", "text/csv; charset=UTF-8")
                .header("Content-Disposition", "attachment; filename=\"attendance-grid.csv\"")
                .body(grid.csv().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @PostMapping("/validate")
    public ResponseEntity<ErpProvider.ValidationResult> validate(@Valid @RequestBody ErpSessionRequest request) {
        ensureSessionsVisible(request.getSessionIds());
        return ResponseEntity.ok(provider.validateMappings(request.getSessionIds()));
    }

    @PostMapping("/export")
    public ResponseEntity<ErpProvider.ExportResult> export(@Valid @RequestBody ErpSessionRequest request) {
        ensureSessionsVisible(request.getSessionIds());
        ErpProvider.ExportResult result = provider.submitAttendance(request.getSessionIds());
        return result.generated() ? ResponseEntity.ok(result) : ResponseEntity.badRequest().body(result);
    }

    @PostMapping("/sync")
    public ResponseEntity<List<ErpSyncService.SyncResult>> sync(
            @Valid @RequestBody ErpSessionRequest request,
            @RequestParam(defaultValue = "false") boolean simulateFailure,
            Principal principal) {
        String username = principal == null ? "admin" : principal.getName();
        return ResponseEntity.ok(syncService.export(request.getSessionIds(), username, simulateFailure));
    }

    @PostMapping("/mock/{scenario}/{sessionId}")
    public ResponseEntity<ErpSyncService.SyncResult> mock(
            @PathVariable MockErpProvider.Scenario scenario,
            @PathVariable Long sessionId,
            Principal principal) {
        String username = principal == null ? "admin" : principal.getName();
        return ResponseEntity.ok(syncService.mockScenario(sessionId, username, scenario));
    }

    private void ensureSessionsVisible(List<Long> sessionIds) {
        if (sessionIds == null) return;
        for (Long id : sessionIds) {
            if (!sessionRepository.existsById(id)) {
                throw new ResourceNotFoundException("Session " + id + " was not found");
            }
        }
    }

    @GetMapping("/sync-records")
    public ResponseEntity<List<ErpSyncRecord>> syncRecords() {
        return ResponseEntity.ok(syncService.list());
    }

    @GetMapping("/sync-records/{recordId}/audit")
    public ResponseEntity<List<ErpSyncAudit>> audit(@PathVariable Long recordId) {
        return ResponseEntity.ok(syncService.audit(recordId));
    }

    @GetMapping("/status")
    public ResponseEntity<ErpProvider.SubmissionStatus> status(@RequestParam String fileName) {
        Path requested = provider.exportDirectory().resolve(fileName).normalize();
        if (!requested.startsWith(provider.exportDirectory()) || fileName.contains("/") || fileName.contains("\\")) {
            return ResponseEntity.badRequest().body(provider.getSubmissionStatus(null));
        }
        return ResponseEntity.ok(provider.getSubmissionStatus(requested));
    }

    @GetMapping("/info")
    public ResponseEntity<Map<String, String>> info() {
        return ResponseEntity.ok(Map.of(
                "provider", "LOCAL_CSV",
                "status", "ERP_UNAVAILABLE_LOCAL_GENERATION_ONLY",
                "exportDirectory", provider.exportDirectory().toString(),
                "format", "student_id,student_name,subject,date,status"
        ));
    }
}
