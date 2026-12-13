package com.classsight.controller;

import com.classsight.entity.*;
import com.classsight.repository.UserRepository;
import com.classsight.service.CollegeFlowService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** College-flow endpoints: settings, rosters, on-duty events, photo warnings. */
@RestController
@RequestMapping("/api")
public class CollegeFlowController {

    private final CollegeFlowService flow;
    private final UserRepository userRepo;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.classsight.service.PlanGuard planGuard;

    public CollegeFlowController(CollegeFlowService flow, UserRepository userRepo) {
        this.flow = flow;
        this.userRepo = userRepo;
    }

    private void requireOnDutyFeature() {
        if (planGuard != null) planGuard.requireFeature("FT21");
    }

    private void requireBulkCorrectionFeature() {
        if (planGuard != null) planGuard.requireFeature("FT29");
    }

    private User actor(UserDetails details) {
        return userRepo.findByUsername(details.getUsername())
                .orElseThrow(() -> new IllegalStateException("User not found"));
    }

    // ── Institution settings ────────────────────────────────────────────────

    @GetMapping("/institution/settings")
    public ResponseEntity<InstitutionSettings> getSettings() {
        return ResponseEntity.ok(flow.getSettings());
    }

    @PutMapping("/institution/settings")
    public ResponseEntity<InstitutionSettings> updateSettings(
            @RequestBody Map<String, Object> body,
            @AuthenticationPrincipal UserDetails details) {
        Integer lectures = body.get("lecturesPerDay") instanceof Number n ? n.intValue() : null;
        BigDecimal warning = body.get("attendanceWarningPercent") != null
                ? new BigDecimal(body.get("attendanceWarningPercent").toString()) : null;
        Boolean onDuty = body.get("onDutyAsPresent") != null
                ? Boolean.parseBoolean(body.get("onDutyAsPresent").toString()) : null;
        return ResponseEntity.ok(flow.updateSettings(actor(details), lectures, warning, onDuty));
    }

    // ── Class roster ────────────────────────────────────────────────────────

    @GetMapping("/classes/{classSectionId}/roster")
    public ResponseEntity<List<ClassRosterEntry>> roster(@PathVariable Long classSectionId) {
        return ResponseEntity.ok(flow.listRoster(classSectionId));
    }

    @PostMapping("/classes/{classSectionId}/roster")
    public ResponseEntity<ClassRosterEntry> addRoster(
            @PathVariable Long classSectionId,
            @RequestBody Map<String, Object> body,
            @AuthenticationPrincipal UserDetails details) {
        Long studentId = Long.valueOf(body.get("studentId").toString());
        return ResponseEntity.ok(flow.addRosterEntry(actor(details), classSectionId, studentId,
                (String) body.get("entryType"), (String) body.get("labBatch")));
    }

    @DeleteMapping("/classes/{classSectionId}/roster/{studentId}")
    public ResponseEntity<Void> removeRoster(
            @PathVariable Long classSectionId, @PathVariable Long studentId,
            @AuthenticationPrincipal UserDetails details) {
        flow.removeRosterEntry(actor(details), classSectionId, studentId);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/classes/{classSectionId}/class-teacher")
    public ResponseEntity<ClassSection> assignClassTeacher(
            @PathVariable Long classSectionId,
            @RequestBody Map<String, Object> body,
            @AuthenticationPrincipal UserDetails details) {
        Long teacherId = body.get("teacherId") != null ? Long.valueOf(body.get("teacherId").toString()) : null;
        return ResponseEntity.ok(flow.assignClassTeacher(actor(details), classSectionId, teacherId));
    }

    // ── On-duty events ──────────────────────────────────────────────────────

    @GetMapping("/on-duty/events")
    public ResponseEntity<List<OnDutyEvent>> listEvents(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        requireOnDutyFeature();
        return ResponseEntity.ok(flow.listEvents(date));
    }

    @PostMapping("/on-duty/events")
    public ResponseEntity<OnDutyEvent> createEvent(
            @RequestBody Map<String, Object> body,
            @AuthenticationPrincipal UserDetails details) {
        requireOnDutyFeature();
        LocalDate date = LocalDate.parse(body.get("eventDate").toString());
        Boolean wholeDay = body.get("wholeDay") != null && Boolean.parseBoolean(body.get("wholeDay").toString());
        List<Long> sessionIds = new ArrayList<>();
        if (body.get("classSessionIds") instanceof List<?> list) {
            for (Object o : list) sessionIds.add(Long.valueOf(o.toString()));
        }
        Map<Long, Integer> quotas = new LinkedHashMap<>();
        if (body.get("teacherQuotas") instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> e : map.entrySet()) {
                quotas.put(Long.valueOf(e.getKey().toString()), Integer.valueOf(e.getValue().toString()));
            }
        }
        return ResponseEntity.ok(flow.createEvent(actor(details), (String) body.get("title"), date,
                wholeDay, sessionIds, quotas));
    }

    @GetMapping("/on-duty/events/{eventId}")
    public ResponseEntity<Map<String, Object>> eventDetail(@PathVariable Long eventId) {
        requireOnDutyFeature();
        return ResponseEntity.ok(flow.eventDetail(eventId));
    }

    @DeleteMapping("/on-duty/events/{eventId}")
    public ResponseEntity<Void> removeEvent(@PathVariable Long eventId,
                                            @AuthenticationPrincipal UserDetails details) {
        requireOnDutyFeature();
        flow.removeEvent(actor(details), eventId);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/on-duty/events/{eventId}/quotas/{teacherId}")
    public ResponseEntity<Void> setQuota(@PathVariable Long eventId, @PathVariable Long teacherId,
                                         @RequestBody Map<String, Object> body,
                                         @AuthenticationPrincipal UserDetails details) {
        requireOnDutyFeature();
        flow.setQuota(actor(details), eventId, teacherId, Integer.valueOf(body.get("quota").toString()));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/on-duty/events/{eventId}/selections")
    public ResponseEntity<OnDutySelection> addSelection(
            @PathVariable Long eventId,
            @RequestBody Map<String, Object> body,
            @AuthenticationPrincipal UserDetails details) {
        requireOnDutyFeature();
        Long studentId = Long.valueOf(body.get("studentId").toString());
        Long teacherId = body.get("teacherId") != null ? Long.valueOf(body.get("teacherId").toString()) : null;
        return ResponseEntity.ok(flow.addSelection(actor(details), eventId, studentId, teacherId));
    }

    @DeleteMapping("/on-duty/selections/{selectionId}")
    public ResponseEntity<Void> removeSelection(@PathVariable Long selectionId,
                                                @AuthenticationPrincipal UserDetails details) {
        requireOnDutyFeature();
        flow.removeSelection(actor(details), selectionId);
        return ResponseEntity.noContent().build();
    }

    // ── Post-finalise on-duty override ──────────────────────────────────────

    @PutMapping("/attendance-records/{recordId}/on-duty")
    public ResponseEntity<AttendanceRecord> setOnDuty(
            @PathVariable Long recordId,
            @RequestBody Map<String, Object> body,
            @AuthenticationPrincipal UserDetails details) {
        requireOnDutyFeature();
        boolean onDuty = body.get("onDuty") == null || Boolean.parseBoolean(body.get("onDuty").toString());
        return ResponseEntity.ok(flow.setOnDuty(actor(details), recordId, onDuty,
                (String) body.get("reason")));
    }

    // ── Bulk post-finalise correction ───────────────────────────────────────

    @GetMapping("/attendance-sessions/{sessionId}/bulk-correction")
    public ResponseEntity<Map<String, Object>> correctionView(
            @PathVariable Long sessionId,
            @AuthenticationPrincipal UserDetails details) {
        requireBulkCorrectionFeature();
        return ResponseEntity.ok(flow.correctionView(actor(details), sessionId));
    }

    @PostMapping("/attendance-sessions/{sessionId}/bulk-correction")
    public ResponseEntity<Map<String, Object>> bulkCorrect(
            @PathVariable Long sessionId,
            @RequestBody Map<String, Object> body,
            @AuthenticationPrincipal UserDetails details) {
        requireBulkCorrectionFeature();
        List<Map<String, Object>> corrections = new ArrayList<>();
        if (body.get("corrections") instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    Map<String, Object> correction = new LinkedHashMap<>();
                    map.forEach((key, value) -> correction.put(String.valueOf(key), value));
                    corrections.add(correction);
                }
            }
        }
        return ResponseEntity.ok(flow.bulkCorrect(actor(details), sessionId, corrections,
                body.get("reason") == null ? null : body.get("reason").toString()));
    }

    // ── Capture photo warnings ──────────────────────────────────────────────

    @GetMapping("/capture-warnings")
    public ResponseEntity<List<CapturePhotoWarning>> photoWarnings() {
        return ResponseEntity.ok(flow.listPhotoWarnings());
    }

    @PostMapping("/capture-warnings/{warningId}/acknowledge")
    public ResponseEntity<CapturePhotoWarning> ackWarning(@PathVariable Long warningId,
                                                          @AuthenticationPrincipal UserDetails details) {
        return ResponseEntity.ok(flow.acknowledgePhotoWarning(actor(details), warningId));
    }
}
