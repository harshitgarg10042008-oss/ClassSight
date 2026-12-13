package com.classsight.service;

import com.classsight.entity.*;
import com.classsight.exception.ResourceNotFoundException;
import com.classsight.repository.*;
import com.classsight.security.TenantContext;
import com.classsight.security.TenantGuard;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;

/**
 * College-flow features: institution settings, class rosters, on-duty events
 * with per-teacher quotas, post-finalise absent→on-duty overrides, and
 * recognition conflict flagging (on-duty / approved-leave students seen in class).
 */
@Service
public class CollegeFlowService {

    public static final String CONFLICT_ON_DUTY = "ON_DUTY";
    public static final String CONFLICT_APPROVED_LEAVE = "APPROVED_LEAVE";
    public static final int LATE_THRESHOLD_MINUTES = 10;

    private final InstitutionSettingsRepository settingsRepo;
    private final ClassRosterEntryRepository rosterRepo;
    private final ClassSectionRepository classSectionRepo;
    private final OnDutyEventRepository eventRepo;
    private final OnDutySessionChoiceRepository choiceRepo;
    private final OnDutySelectionRepository selectionRepo;
    private final OnDutyTeacherQuotaRepository quotaRepo;
    private final CapturePhotoWarningRepository warningRepo;
    private final ClassSessionRepository classSessionRepo;
    private final AttendanceSessionRepository sessionRepo;
    private final AttendanceRecordRepository recordRepo;
    private final AttendanceOverrideAuditRepository auditRepo;
    private final StudentLeaveRepository leaveRepo;
    private final StudentRepository studentRepo;
    private final UserRepository userRepo;

    public CollegeFlowService(InstitutionSettingsRepository settingsRepo,
                              ClassRosterEntryRepository rosterRepo,
                              ClassSectionRepository classSectionRepo,
                              OnDutyEventRepository eventRepo,
                              OnDutySessionChoiceRepository choiceRepo,
                              OnDutySelectionRepository selectionRepo,
                              OnDutyTeacherQuotaRepository quotaRepo,
                              CapturePhotoWarningRepository warningRepo,
                              ClassSessionRepository classSessionRepo,
                              AttendanceSessionRepository sessionRepo,
                              AttendanceRecordRepository recordRepo,
                              AttendanceOverrideAuditRepository auditRepo,
                              StudentLeaveRepository leaveRepo,
                              StudentRepository studentRepo,
                              UserRepository userRepo) {
        this.settingsRepo = settingsRepo;
        this.rosterRepo = rosterRepo;
        this.classSectionRepo = classSectionRepo;
        this.eventRepo = eventRepo;
        this.choiceRepo = choiceRepo;
        this.selectionRepo = selectionRepo;
        this.quotaRepo = quotaRepo;
        this.warningRepo = warningRepo;
        this.classSessionRepo = classSessionRepo;
        this.sessionRepo = sessionRepo;
        this.recordRepo = recordRepo;
        this.auditRepo = auditRepo;
        this.leaveRepo = leaveRepo;
        this.studentRepo = studentRepo;
        this.userRepo = userRepo;
    }

    // ── Institution settings ────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public InstitutionSettings getSettings() {
        return settingsRepo.findById(TenantContext.requireTenantId())
                .orElseGet(InstitutionSettings::new);
    }

    @Transactional
    public InstitutionSettings updateSettings(User actor, Integer lecturesPerDay,
                                              java.math.BigDecimal warningPercent, Boolean onDutyAsPresent) {
        requireManager(actor);
        InstitutionSettings s = settingsRepo.findById(TenantContext.requireTenantId())
                .orElseGet(() -> {
                    InstitutionSettings created = new InstitutionSettings();
                    created.setTenantId(TenantContext.requireTenantId());
                    return created;
                });
        if (lecturesPerDay != null) {
            if (lecturesPerDay < 1 || lecturesPerDay > 24) {
                throw new IllegalArgumentException("lecturesPerDay must be between 1 and 24");
            }
            s.setLecturesPerDay(lecturesPerDay);
        }
        if (warningPercent != null) {
            if (warningPercent.signum() < 0 || warningPercent.compareTo(new java.math.BigDecimal("100")) > 0) {
                throw new IllegalArgumentException("attendanceWarningPercent must be between 0 and 100");
            }
            s.setAttendanceWarningPercent(warningPercent);
        }
        if (onDutyAsPresent != null) s.setOnDutyAsPresent(onDutyAsPresent);
        return settingsRepo.save(s);
    }

    // ── Class roster ────────────────────────────────────────────────────────

    private ClassSection requireSection(Long classSectionId) {
        ClassSection section = classSectionRepo.findById(classSectionId)
                .orElseThrow(() -> new ResourceNotFoundException("Class section not found: " + classSectionId));
        TenantGuard.requireSameTenant(section.getTenantId(), "Class section");
        return section;
    }

    @Transactional(readOnly = true)
    public List<ClassRosterEntry> listRoster(Long classSectionId) {
        requireSection(classSectionId);
        return rosterRepo.findByClassSection_Id(classSectionId);
    }

    @Transactional
    public ClassRosterEntry addRosterEntry(User actor, Long classSectionId, Long studentId,
                                           String entryType, String labBatch) {
        requireRosterEditor(actor);
        ClassSection section = requireSection(classSectionId);
        Student student = studentRepo.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found: " + studentId));
        TenantGuard.requireSameTenant(student.getTenantId(), "Student");
        ClassRosterEntry.EntryType type;
        try {
            type = ClassRosterEntry.EntryType.valueOf(entryType == null ? "REGULAR" : entryType.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("entryType must be REGULAR, VISITING or LAB_BATCH");
        }
        ClassRosterEntry existing = rosterRepo
                .findByClassSection_IdAndStudent_Id(classSectionId, studentId).orElse(null);
        if (existing != null && Boolean.TRUE.equals(existing.getActive())) {
            throw new IllegalStateException("Student is already on this roster");
        }
        ClassRosterEntry entry = existing != null ? existing : new ClassRosterEntry();
        entry.setClassSection(section);
        entry.setStudent(student);
        entry.setEntryType(type);
        entry.setLabBatch(type == ClassRosterEntry.EntryType.LAB_BATCH ? labBatch : null);
        entry.setActive(true);
        return rosterRepo.save(entry);
    }

    @Transactional
    public void removeRosterEntry(User actor, Long classSectionId, Long studentId) {
        requireRosterEditor(actor);
        requireSection(classSectionId);
        ClassRosterEntry entry = rosterRepo
                .findByClassSection_IdAndStudent_Id(classSectionId, studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Roster entry not found"));
        entry.setActive(false);
        rosterRepo.save(entry);
    }

    @Transactional
    public ClassSection assignClassTeacher(User actor, Long classSectionId, Long teacherId) {
        requireRosterEditor(actor);
        ClassSection section = requireSection(classSectionId);
        if (teacherId == null) {
            section.setClassTeacher(null);
            return classSectionRepo.save(section);
        }
        User teacher = userRepo.findById(teacherId)
                .orElseThrow(() -> new ResourceNotFoundException("Teacher not found: " + teacherId));
        TenantGuard.requireSameTenant(teacher.getTenantId(), "Teacher");
        if (teacher.getRole() != User.Role.TEACHER && teacher.getRole() != User.Role.HOD) {
            throw new IllegalArgumentException("Class teacher must be a TEACHER or HOD user");
        }
        section.setClassTeacher(teacher);
        return classSectionRepo.save(section);
    }

    // ── On-duty events ──────────────────────────────────────────────────────

    @Transactional
    public OnDutyEvent createEvent(User actor, String title, LocalDate eventDate,
                                   Boolean wholeDay, List<Long> classSessionIds,
                                   Map<Long, Integer> teacherQuotas) {
        requireManager(actor);
        if (title == null || title.isBlank()) throw new IllegalArgumentException("title is required");
        if (eventDate == null) throw new IllegalArgumentException("eventDate is required");
        OnDutyEvent event = new OnDutyEvent();
        event.setTitle(title.trim());
        event.setEventDate(eventDate);
        event.setWholeDay(Boolean.TRUE.equals(wholeDay));
        event.setCreatedBy(actor.getId());
        event = eventRepo.save(event);

        if (!Boolean.TRUE.equals(wholeDay)) {
            if (classSessionIds == null || classSessionIds.isEmpty()) {
                throw new IllegalArgumentException("Choose at least one lecture or mark the event whole-day");
            }
            for (Long sessionId : classSessionIds) {
                ClassSession cs = classSessionRepo.findById(sessionId)
                        .orElseThrow(() -> new ResourceNotFoundException("Class session not found: " + sessionId));
                TenantGuard.requireSameTenant(cs.getTenantId(), "Class session");
                if (!cs.getDate().equals(eventDate)) {
                    throw new IllegalArgumentException("Lecture " + sessionId + " is not on " + eventDate);
                }
                OnDutySessionChoice choice = new OnDutySessionChoice();
                choice.setEventId(event.getId());
                choice.setClassSessionId(sessionId);
                choice.setTenantId(TenantContext.requireTenantId());
                choiceRepo.save(choice);
            }
        }
        if (teacherQuotas != null) {
            for (Map.Entry<Long, Integer> e : teacherQuotas.entrySet()) {
                setQuota(actor, event.getId(), e.getKey(), e.getValue());
            }
        }
        return event;
    }

    @Transactional
    public void setQuota(User actor, Long eventId, Long teacherId, Integer quota) {
        requireManager(actor);
        OnDutyEvent event = requireEvent(eventId);
        if (quota == null || quota < 0) throw new IllegalArgumentException("quota must be >= 0");
        User teacher = userRepo.findById(teacherId)
                .orElseThrow(() -> new ResourceNotFoundException("Teacher not found: " + teacherId));
        TenantGuard.requireSameTenant(teacher.getTenantId(), "Teacher");
        OnDutyTeacherQuota q = quotaRepo.findByEventIdAndTeacherId(event.getId(), teacherId)
                .orElseGet(OnDutyTeacherQuota::new);
        q.setEventId(event.getId());
        q.setTeacherId(teacherId);
        q.setTenantId(TenantContext.requireTenantId());
        q.setQuota(quota);
        quotaRepo.save(q);
        // Selections beyond the new (lower) quota stay recorded but block new picks.
    }

    @Transactional(readOnly = true)
    public List<OnDutyEvent> listEvents(LocalDate date) {
        Long tenant = TenantContext.requireTenantId();
        return date != null
                ? eventRepo.findByTenantIdAndEventDateAndRemovedAtIsNullOrderByCreatedAtDesc(tenant, date)
                : eventRepo.findByTenantIdAndRemovedAtIsNullOrderByEventDateDesc(tenant);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> eventDetail(Long eventId) {
        OnDutyEvent event = requireEvent(eventId);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("event", event);
        m.put("sessionChoices", choiceRepo.findByEventId(eventId));
        m.put("quotas", quotaRepo.findByEventId(eventId));
        m.put("selections", selectionRepo.findByEventIdAndRemovedAtIsNull(eventId));
        return m;
    }

    @Transactional
    public OnDutySelection addSelection(User actor, Long eventId, Long studentId, Long teacherId) {
        OnDutyEvent event = requireEvent(eventId);
        Long tenant = TenantContext.requireTenantId();
        User teacher;
        if (actor.getRole() == User.Role.TEACHER) {
            if (!actor.getId().equals(teacherId)) {
                throw new AccessDeniedException("Teachers can only pick students for themselves");
            }
            teacher = actor;
        } else {
            requireManager(actor);
            teacher = userRepo.findById(teacherId)
                    .orElseThrow(() -> new ResourceNotFoundException("Teacher not found: " + teacherId));
            TenantGuard.requireSameTenant(teacher.getTenantId(), "Teacher");
        }
        Student student = studentRepo.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found: " + studentId));
        TenantGuard.requireSameTenant(student.getTenantId(), "Student");

        if (selectionRepo.existsByTenantIdAndEventIdAndStudent_IdAndRemovedAtIsNull(tenant, eventId, studentId)) {
            throw new IllegalStateException("Student is already picked for this event");
        }
        long picked = selectionRepo.countByTenantIdAndEventIdAndTeacher_IdAndRemovedAtIsNull(tenant, eventId, teacher.getId());
        int quota = quotaRepo.findByEventIdAndTeacherId(eventId, teacher.getId())
                .map(OnDutyTeacherQuota::getQuota).orElse(0);
        if (picked >= quota) {
            throw new IllegalStateException("Teacher quota reached (" + quota + ")");
        }
        OnDutySelection selection = new OnDutySelection();
        selection.setEventId(eventId);
        selection.setStudent(student);
        selection.setTeacher(teacher);
        selection.setQuotaLimit(quota);
        return selectionRepo.save(selection);
    }

    @Transactional
    public void removeSelection(User actor, Long selectionId) {
        requireManager(actor);
        OnDutySelection selection = selectionRepo.findById(selectionId)
                .orElseThrow(() -> new ResourceNotFoundException("On-duty selection not found: " + selectionId));
        TenantGuard.requireSameTenant(selection.getTenantId(), "On-duty selection");
        selection.setRemovedAt(LocalDateTime.now());
        selection.setRemovedBy(actor.getId());
        selectionRepo.save(selection);
    }

    @Transactional
    public void removeEvent(User actor, Long eventId) {
        requireManager(actor);
        OnDutyEvent event = requireEvent(eventId);
        event.setRemovedAt(LocalDateTime.now());
        event.setRemovedBy(actor.getId());
        eventRepo.save(event);
    }

    private OnDutyEvent requireEvent(Long eventId) {
        OnDutyEvent event = eventRepo.findById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("On-duty event not found: " + eventId));
        TenantGuard.requireSameTenant(event.getTenantId(), "On-duty event");
        if (event.getRemovedAt() != null) {
            throw new ResourceNotFoundException("On-duty event not found: " + eventId);
        }
        return event;
    }

    // ── Conflict flagging + late ────────────────────────────────────────────

    /** Date the attendance session belongs to (timetable date, else capture date). */
    public LocalDate sessionDate(AttendanceSession session) {
        if (session.getClassSession() != null && session.getClassSession().getDate() != null) {
            return session.getClassSession().getDate();
        }
        LocalDateTime at = session.getStartedAt() != null ? session.getStartedAt() : session.getCreatedAt();
        return at == null ? LocalDate.now() : at.toLocalDate();
    }

    /**
     * Flags PRESENT records whose student was on-duty or on approved leave that day.
     * The record stays PRESENT — the flag is informational for the teacher/HOD.
     */
    @Transactional
    public void flagConflicts(AttendanceSession session) {
        Long tenant = TenantContext.requireTenantId();
        LocalDate date = sessionDate(session);
        Long classSessionId = session.getClassSession() != null ? session.getClassSession().getId() : null;
        for (AttendanceRecord record : session.getAttendanceRecords()) {
            if (record.getStatus() != AttendanceRecord.AttendanceStatus.PRESENT) {
                record.setConflictFlag(null);
                continue;
            }
            String flag = conflictFor(tenant, record.getStudent().getId(), date, classSessionId);
            record.setConflictFlag(flag);
            recordRepo.save(record);
        }
    }

    private String conflictFor(Long tenant, Long studentId, LocalDate date, Long classSessionId) {
        for (OnDutySelection sel : selectionRepo.findActiveForStudentOnDate(tenant, studentId, date)) {
            OnDutyEvent event = eventRepo.findById(sel.getEventId()).orElse(null);
            if (event == null) continue;
            if (Boolean.TRUE.equals(event.getWholeDay())
                    || (classSessionId != null && choiceRepo.existsByEventIdAndClassSessionId(event.getId(), classSessionId))) {
                return CONFLICT_ON_DUTY;
            }
        }
        if (!leaveRepo.findApprovedLeaveOnDate(studentId, date).isEmpty()) {
            return CONFLICT_APPROVED_LEAVE;
        }
        return null;
    }

    /** True when the lecture started more than LATE_THRESHOLD_MINUTES ago. */
    public boolean isLateEligible(AttendanceSession session, LocalDateTime now) {
        ClassSession cs = session.getClassSession();
        LocalDateTime start;
        if (cs != null && cs.getDate() != null && cs.getStartTime() != null) {
            start = cs.getDate().atTime(cs.getStartTime());
        } else {
            start = session.getStartedAt();
        }
        if (start == null) return false;
        return now.isAfter(start.plusMinutes(LATE_THRESHOLD_MINUTES));
    }

    // ── Post-finalise absent → on-duty ──────────────────────────────────────

    @Transactional
    public AttendanceRecord setOnDuty(User actor, Long recordId, boolean onDuty, String reason) {
        AttendanceRecord record = recordRepo.findById(recordId)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance record not found: " + recordId));
        TenantGuard.requireSameTenant(record.getTenantId(), "Attendance record");
        AttendanceSession session = record.getSession();
        boolean admin = actor.getRole() == User.Role.INSTITUTION_ADMIN || actor.getRole() == User.Role.HOD;
        boolean owner = session.getFaculty() != null && session.getFaculty().getId().equals(actor.getId());
        if (!admin && !owner) {
            throw new AccessDeniedException("Only the HOD or this lecture's teacher can change on-duty status");
        }
        if (session.getStatus() != AttendanceSession.SessionStatus.FINALIZED) {
            throw new IllegalStateException("Attendance must be finalised before changing on-duty status");
        }
        AttendanceRecord.AttendanceStatus target = onDuty
                ? AttendanceRecord.AttendanceStatus.ON_DUTY
                : AttendanceRecord.AttendanceStatus.ABSENT;
        AttendanceRecord.AttendanceStatus allowed = onDuty
                ? AttendanceRecord.AttendanceStatus.ABSENT
                : AttendanceRecord.AttendanceStatus.ON_DUTY;
        if (record.getStatus() != allowed) {
            throw new IllegalStateException("Only " + allowed + " records can be changed to " + target);
        }
        String old = record.getStatus().name();
        record.setStatus(target);
        record.setReviewStatus(AttendanceRecord.ReviewStatus.APPROVED);
        record.setReviewedBy(actor.getId());
        record.setReviewedAt(LocalDateTime.now());
        recordRepo.save(record);

        AttendanceOverrideAudit audit = new AttendanceOverrideAudit();
        audit.setSession(session);
        audit.setRecord(record);
        audit.setStudent(record.getStudent());
        audit.setOldStatus(old);
        audit.setNewStatus(target.name());
        audit.setModifiedBy(actor);
        audit.setReason(reason == null || reason.isBlank() ? "On-duty status change" : reason);
        auditRepo.save(audit);
        return record;
    }

    // ── Bulk post-finalise correction ───────────────────────────────────────

    private static final Set<AttendanceRecord.AttendanceStatus> BULK_CORRECTION_TARGETS = Set.of(
            AttendanceRecord.AttendanceStatus.PRESENT,
            AttendanceRecord.AttendanceStatus.ABSENT,
            AttendanceRecord.AttendanceStatus.LATE,
            AttendanceRecord.AttendanceStatus.ON_DUTY,
            AttendanceRecord.AttendanceStatus.APPROVED_LEAVE);

    private AttendanceSession requireCorrectableSession(User actor, Long sessionId) {
        AttendanceSession session = sessionRepo.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance session not found: " + sessionId));
        TenantGuard.requireSameTenant(session.getTenantId(), "Attendance session");
        boolean admin = actor != null && (actor.getRole() == User.Role.INSTITUTION_ADMIN || actor.getRole() == User.Role.HOD);
        boolean owner = session.getFaculty() != null && actor != null && session.getFaculty().getId().equals(actor.getId());
        if (!admin && !owner) {
            throw new AccessDeniedException("Only the HOD or this lecture's teacher can correct attendance");
        }
        return session;
    }

    private String studentDisplayName(Student student) {
        String name = ((student.getFirstName() == null ? "" : student.getFirstName()) + " "
                + (student.getLastName() == null ? "" : student.getLastName())).trim();
        return name.isEmpty() ? "Student #" + student.getId() : name;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> correctionView(User actor, Long sessionId) {
        AttendanceSession session = requireCorrectableSession(actor, sessionId);
        List<Map<String, Object>> records = session.getAttendanceRecords().stream()
                .sorted(Comparator.comparing((AttendanceRecord r) -> r.getStudent().getRollNumber() == null ? "" : r.getStudent().getRollNumber())
                        .thenComparing(r -> studentDisplayName(r.getStudent())))
                .map(record -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("recordId", record.getId());
                    row.put("studentId", record.getStudent().getId());
                    row.put("studentName", studentDisplayName(record.getStudent()));
                    row.put("rollNumber", record.getStudent().getRollNumber());
                    row.put("status", record.getStatus() == null ? null : record.getStatus().name());
                    row.put("conflictFlag", record.getConflictFlag());
                    return row;
                }).toList();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sessionId", session.getId());
        result.put("status", session.getStatus() == null ? null : session.getStatus().name());
        result.put("records", records);
        return result;
    }

    @Transactional
    public Map<String, Object> bulkCorrect(User actor, Long sessionId, List<Map<String, Object>> corrections,
                                           String globalReason) {
        AttendanceSession session = requireCorrectableSession(actor, sessionId);
        if (session.getStatus() != AttendanceSession.SessionStatus.FINALIZED) {
            throw new IllegalStateException("Attendance must be finalised before bulk correction");
        }
        if (corrections == null || corrections.isEmpty()) {
            throw new IllegalArgumentException("At least one correction is required");
        }
        List<AttendanceRecord> records = new ArrayList<>(session.getAttendanceRecords());
        int updated = 0;
        int skipped = 0;
        Set<Long> seen = new HashSet<>();
        for (Map<String, Object> correction : corrections) {
            if (correction == null) throw new IllegalArgumentException("Correction entries cannot be empty");
            AttendanceRecord record = findCorrectionRecord(records, correction);
            if (record == null) {
                throw new ResourceNotFoundException("Attendance record not found in this session");
            }
            if (!seen.add(record.getId())) {
                throw new IllegalArgumentException("Each attendance record can only be corrected once per request");
            }
            AttendanceRecord.AttendanceStatus target = parseCorrectionStatus(correction.get("status"));
            String reason = correction.get("reason") instanceof String s && !s.isBlank() ? s.trim() : globalReason;
            if (reason == null || reason.isBlank()) {
                throw new IllegalArgumentException("A correction reason is required");
            }
            String oldStatus = record.getStatus() == null ? null : record.getStatus().name();
            if (target.name().equals(oldStatus)) {
                skipped++;
                continue;
            }
            record.setStatus(target);
            record.setReviewStatus(AttendanceRecord.ReviewStatus.APPROVED);
            record.setReviewedBy(actor.getId());
            record.setReviewedAt(LocalDateTime.now());
            recordRepo.save(record);

            AttendanceOverrideAudit audit = new AttendanceOverrideAudit();
            audit.setSession(session);
            audit.setRecord(record);
            audit.setStudent(record.getStudent());
            audit.setOldStatus(oldStatus);
            audit.setNewStatus(target.name());
            audit.setModifiedBy(actor);
            audit.setReason("Bulk correction: " + reason.trim());
            auditRepo.save(audit);
            updated++;
        }
        if (updated > 0) {
            flagConflicts(session);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sessionId", session.getId());
        result.put("status", session.getStatus().name());
        result.put("updated", updated);
        result.put("skipped", skipped);
        return result;
    }

    private AttendanceRecord findCorrectionRecord(List<AttendanceRecord> records, Map<String, Object> correction) {
        Object recordId = correction.get("recordId");
        Object studentId = correction.get("studentId");
        if (recordId != null) {
            long id = Long.parseLong(recordId.toString());
            return records.stream().filter(r -> id == r.getId()).findFirst().orElse(null);
        }
        if (studentId != null) {
            long id = Long.parseLong(studentId.toString());
            return records.stream().filter(r -> r.getStudent() != null && id == r.getStudent().getId()).findFirst().orElse(null);
        }
        throw new IllegalArgumentException("Each correction needs recordId or studentId");
    }

    private AttendanceRecord.AttendanceStatus parseCorrectionStatus(Object value) {
        if (value == null) throw new IllegalArgumentException("Correction status is required");
        try {
            AttendanceRecord.AttendanceStatus status = AttendanceRecord.AttendanceStatus.valueOf(value.toString().trim().toUpperCase());
            if (!BULK_CORRECTION_TARGETS.contains(status)) {
                throw new IllegalArgumentException("Bulk correction cannot set REVIEW status");
            }
            return status;
        } catch (IllegalArgumentException e) {
            if (e.getMessage() != null && e.getMessage().contains("REVIEW")) throw e;
            throw new IllegalArgumentException("Unsupported attendance status: " + value);
        }
    }

    // ── Capture photo warnings ──────────────────────────────────────────────

    public static final int OLD_PHOTO_HOURS = 24;

    public static String sha256Hex(byte[] bytes) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder sb = new StringBuilder(64);
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public LocalDateTime lectureTime(AttendanceSession session) {
        ClassSession cs = session.getClassSession();
        if (cs != null && cs.getDate() != null && cs.getStartTime() != null) {
            return cs.getDate().atTime(cs.getStartTime());
        }
        return session.getStartedAt() != null ? session.getStartedAt() : session.getCreatedAt();
    }

    /**
     * Records capture-photo warnings (old/missing capture time, reused file hash).
     * Warnings never block the capture — they are recorded for the HOD list.
     * Returns the list of triggered warning reasons.
     */
    @Transactional
    public List<String> recordPhotoWarnings(AttendanceSession session, String fileSha256,
                                            LocalDateTime captureTime, Long actorId) {
        Long tenant = TenantContext.requireTenantId();
        List<String> reasons = new ArrayList<>();
        LocalDateTime lecture = lectureTime(session);
        if (captureTime == null) {
            reasons.add("NO_CAPTURE_TIME");
        } else if (lecture != null
                && Math.abs(java.time.Duration.between(captureTime, lecture).toHours()) > OLD_PHOTO_HOURS) {
            reasons.add("OLD_CAPTURE_TIME");
        }
        if (fileSha256 != null && sessionRepo.existsByTenantIdAndFileSha256AndIdNot(tenant, fileSha256, session.getId())) {
            reasons.add("USED_BEFORE");
        }
        for (String reason : reasons) {
            CapturePhotoWarning w = new CapturePhotoWarning();
            w.setTenantId(tenant);
            w.setAttendanceSessionId(session.getId());
            w.setFileSha256(fileSha256);
            w.setCaptureTime(captureTime);
            w.setLectureTime(lecture);
            w.setWarningReason(reason);
            w.setCreatedBy(actorId);
            warningRepo.save(w);
        }
        return reasons;
    }

    @Transactional(readOnly = true)
    public List<CapturePhotoWarning> listPhotoWarnings() {
        return warningRepo.findByTenantIdOrderByCreatedAtDesc(TenantContext.requireTenantId());
    }

    @Transactional
    public CapturePhotoWarning acknowledgePhotoWarning(User actor, Long warningId) {
        requireManager(actor);
        CapturePhotoWarning w = warningRepo.findById(warningId)
                .orElseThrow(() -> new ResourceNotFoundException("Photo warning not found: " + warningId));
        TenantGuard.requireSameTenant(w.getTenantId(), "Photo warning");
        w.setAcknowledged(true);
        return warningRepo.save(w);
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private void requireManager(User actor) {
        if (actor == null) throw new AccessDeniedException("Authentication required");
        if (actor.getRole() != User.Role.HOD && actor.getRole() != User.Role.INSTITUTION_ADMIN) {
            throw new AccessDeniedException("Only the HOD or institution admin can do this");
        }
    }

    private void requireRosterEditor(User actor) {
        if (actor == null) throw new AccessDeniedException("Authentication required");
        if (actor.getRole() != User.Role.HOD && actor.getRole() != User.Role.INSTITUTION_ADMIN
                && actor.getRole() != User.Role.TEACHER) {
            throw new AccessDeniedException("Only HOD, admin or a teacher can edit the roster");
        }
    }
}
