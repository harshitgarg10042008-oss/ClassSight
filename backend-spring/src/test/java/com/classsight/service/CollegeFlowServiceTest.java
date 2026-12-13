package com.classsight.service;

import com.classsight.entity.*;
import com.classsight.repository.*;
import com.classsight.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

class CollegeFlowServiceTest {

    private static final Long TENANT = 1L;

    private final InstitutionSettingsRepository settingsRepo = mock(InstitutionSettingsRepository.class);
    private final ClassRosterEntryRepository rosterRepo = mock(ClassRosterEntryRepository.class);
    private final ClassSectionRepository classSectionRepo = mock(ClassSectionRepository.class);
    private final OnDutyEventRepository eventRepo = mock(OnDutyEventRepository.class);
    private final OnDutySessionChoiceRepository choiceRepo = mock(OnDutySessionChoiceRepository.class);
    private final OnDutySelectionRepository selectionRepo = mock(OnDutySelectionRepository.class);
    private final OnDutyTeacherQuotaRepository quotaRepo = mock(OnDutyTeacherQuotaRepository.class);
    private final CapturePhotoWarningRepository warningRepo = mock(CapturePhotoWarningRepository.class);
    private final ClassSessionRepository classSessionRepo = mock(ClassSessionRepository.class);
    private final AttendanceSessionRepository sessionRepo = mock(AttendanceSessionRepository.class);
    private final AttendanceRecordRepository recordRepo = mock(AttendanceRecordRepository.class);
    private final AttendanceOverrideAuditRepository auditRepo = mock(AttendanceOverrideAuditRepository.class);
    private final StudentLeaveRepository leaveRepo = mock(StudentLeaveRepository.class);
    private final StudentRepository studentRepo = mock(StudentRepository.class);
    private final UserRepository userRepo = mock(UserRepository.class);

    private final CollegeFlowService service = new CollegeFlowService(
            settingsRepo, rosterRepo, classSectionRepo, eventRepo, choiceRepo, selectionRepo,
            quotaRepo, warningRepo, classSessionRepo, sessionRepo, recordRepo, auditRepo,
            leaveRepo, studentRepo, userRepo);

    @AfterEach
    void clear() { TenantContext.clear(); }

    private User user(long id, User.Role role) {
        User u = new User();
        u.setId(id);
        u.setRole(role);
        u.setUsername("u" + id);
        u.setTenantId(TENANT);
        return u;
    }

    private OnDutyEvent event() {
        OnDutyEvent e = new OnDutyEvent();
        e.setId(10L);
        e.setTenantId(TENANT);
        e.setTitle("Sports day");
        e.setEventDate(LocalDate.now());
        e.setWholeDay(true);
        return e;
    }

    @Test
    void teacherCannotExceedQuotaAndStudentCannotBePickedTwice() {
        TenantContext.runWithTenant(TENANT, () -> {
            User hod = user(1, User.Role.HOD);
            User teacher = user(5, User.Role.TEACHER);
            Student student = new Student();
            student.setId(7L);
            student.setTenantId(TENANT);

            when(eventRepo.findById(10L)).thenReturn(Optional.of(event()));
            when(studentRepo.findById(7L)).thenReturn(Optional.of(student));
            when(selectionRepo.existsByTenantIdAndEventIdAndStudent_IdAndRemovedAtIsNull(TENANT, 10L, 7L))
                    .thenReturn(false);
            when(quotaRepo.findByEventIdAndTeacherId(10L, 5L))
                    .thenReturn(Optional.of(quota(10L, 5L, 1)));
            when(selectionRepo.countByTenantIdAndEventIdAndTeacher_IdAndRemovedAtIsNull(TENANT, 10L, 5L))
                    .thenReturn(1L);
            when(userRepo.findById(5L)).thenReturn(Optional.of(teacher));
            when(selectionRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

            // quota already reached (1 picked of quota 1)
            assertThrows(IllegalStateException.class,
                    () -> service.addSelection(teacher, 10L, 7L, 5L));

            // double pick blocked even with quota room
            when(selectionRepo.countByTenantIdAndEventIdAndTeacher_IdAndRemovedAtIsNull(TENANT, 10L, 5L))
                    .thenReturn(0L);
            when(selectionRepo.existsByTenantIdAndEventIdAndStudent_IdAndRemovedAtIsNull(TENANT, 10L, 7L))
                    .thenReturn(true);
            assertThrows(IllegalStateException.class,
                    () -> service.addSelection(hod, 10L, 7L, 5L));

            // teacher cannot pick for another teacher
            assertThrows(org.springframework.security.access.AccessDeniedException.class,
                    () -> service.addSelection(teacher, 10L, 7L, 9L));
        });
    }

    private OnDutyTeacherQuota quota(Long eventId, Long teacherId, int q) {
        OnDutyTeacherQuota x = new OnDutyTeacherQuota();
        x.setEventId(eventId);
        x.setTeacherId(teacherId);
        x.setQuota(q);
        return x;
    }

    @Test
    void onDutySelectionWithinQuotaSucceeds() {
        TenantContext.runWithTenant(TENANT, () -> {
            User teacher = user(5, User.Role.TEACHER);
            Student student = new Student();
            student.setId(7L);
            student.setTenantId(TENANT);
            when(eventRepo.findById(10L)).thenReturn(Optional.of(event()));
            when(studentRepo.findById(7L)).thenReturn(Optional.of(student));
            when(selectionRepo.existsByTenantIdAndEventIdAndStudent_IdAndRemovedAtIsNull(TENANT, 10L, 7L))
                    .thenReturn(false);
            when(selectionRepo.countByTenantIdAndEventIdAndTeacher_IdAndRemovedAtIsNull(TENANT, 10L, 5L))
                    .thenReturn(0L);
            when(quotaRepo.findByEventIdAndTeacherId(10L, 5L))
                    .thenReturn(Optional.of(quota(10L, 5L, 2)));
            when(selectionRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

            OnDutySelection saved = service.addSelection(teacher, 10L, 7L, 5L);
            assertEquals(7L, saved.getStudent().getId());
            assertEquals(2, saved.getQuotaLimit());
        });
    }

    @Test
    void flagConflictsMarksOnDutyAndLeaveButKeepsPresent() {
        TenantContext.runWithTenant(TENANT, () -> {
            AttendanceSession session = new AttendanceSession();
            session.setId(3L);
            session.setTenantId(TENANT);
            ClassSession cs = new ClassSession();
            cs.setId(11L);
            cs.setTenantId(TENANT);
            cs.setDate(LocalDate.now());
            session.setClassSession(cs);

            Student s1 = new Student(); s1.setId(1L); s1.setTenantId(TENANT);
            Student s2 = new Student(); s2.setId(2L); s2.setTenantId(TENANT);

            AttendanceRecord r1 = record(1L, s1, AttendanceRecord.AttendanceStatus.PRESENT);
            AttendanceRecord r2 = record(2L, s2, AttendanceRecord.AttendanceStatus.PRESENT);
            session.setAttendanceRecords(new java.util.HashSet<>(List.of(r1, r2)));

            OnDutySelection sel = new OnDutySelection();
            sel.setEventId(10L);
            sel.setStudent(s1);
            when(selectionRepo.findActiveForStudentOnDate(TENANT, 1L, cs.getDate()))
                    .thenReturn(List.of(sel));
            when(eventRepo.findById(10L)).thenReturn(Optional.of(event()));
            when(choiceRepo.existsByEventIdAndClassSessionId(10L, 11L)).thenReturn(true);
            when(selectionRepo.findActiveForStudentOnDate(TENANT, 2L, cs.getDate()))
                    .thenReturn(List.of());
            when(leaveRepo.findApprovedLeaveOnDate(2L, cs.getDate()))
                    .thenReturn(List.of(new StudentLeave()));
            when(recordRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

            service.flagConflicts(session);

            assertEquals(AttendanceRecord.AttendanceStatus.PRESENT, r1.getStatus());
            assertEquals(CollegeFlowService.CONFLICT_ON_DUTY, r1.getConflictFlag());
            assertEquals(CollegeFlowService.CONFLICT_APPROVED_LEAVE, r2.getConflictFlag());
        });
    }

    private AttendanceRecord record(long id, Student s, AttendanceRecord.AttendanceStatus status) {
        AttendanceRecord r = new AttendanceRecord();
        r.setId(id);
        r.setTenantId(TENANT);
        r.setStudent(s);
        r.setStatus(status);
        return r;
    }

    @Test
    void absentToOnDutyAuditedAndWrongTransitionRejected() {
        TenantContext.runWithTenant(TENANT, () -> {
            User hod = user(1, User.Role.HOD);
            User teacher = user(9, User.Role.TEACHER);
            Student s = new Student(); s.setId(4L); s.setTenantId(TENANT);
            AttendanceSession session = new AttendanceSession();
            session.setId(3L); session.setTenantId(TENANT);
            session.setFaculty(teacher);
            session.setStatus(AttendanceSession.SessionStatus.FINALIZED);
            AttendanceRecord rec = record(8L, s, AttendanceRecord.AttendanceStatus.ABSENT);
            rec.setSession(session);

            when(recordRepo.findById(8L)).thenReturn(Optional.of(rec));
            when(recordRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(auditRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

            AttendanceRecord updated = service.setOnDuty(hod, 8L, true, "cover duty");
            assertEquals(AttendanceRecord.AttendanceStatus.ON_DUTY, updated.getStatus());
            verify(auditRepo).save(any(AttendanceOverrideAudit.class));

            // ON_DUTY -> ABSENT is allowed; ABSENT -> ON_DUTY only once
            service.setOnDuty(hod, 8L, false, null);
            assertEquals(AttendanceRecord.AttendanceStatus.ABSENT, rec.getStatus());

            // non-finalised session rejected
            session.setStatus(AttendanceSession.SessionStatus.REVIEW_REQUIRED);
            rec.setStatus(AttendanceRecord.AttendanceStatus.ABSENT);
            assertThrows(IllegalStateException.class, () -> service.setOnDuty(hod, 8L, true, null));

            // unrelated teacher rejected
            session.setStatus(AttendanceSession.SessionStatus.FINALIZED);
            User stranger = user(77, User.Role.TEACHER);
            assertThrows(org.springframework.security.access.AccessDeniedException.class,
                    () -> service.setOnDuty(stranger, 8L, true, null));
        });
    }

    @Test
    void bulkCorrectionUpdatesFinalizedRecordsWithAudit() {
        TenantContext.runWithTenant(TENANT, () -> {
            User hod = user(1, User.Role.HOD);
            User teacher = user(9, User.Role.TEACHER);
            Student absentStudent = new Student(); absentStudent.setId(4L); absentStudent.setTenantId(TENANT);
            absentStudent.setRollNumber("R-4"); absentStudent.setFirstName("Absent"); absentStudent.setLastName("Student");
            Student presentStudent = new Student(); presentStudent.setId(5L); presentStudent.setTenantId(TENANT);
            presentStudent.setRollNumber("R-5"); presentStudent.setFirstName("Present"); presentStudent.setLastName("Student");

            AttendanceSession session = new AttendanceSession();
            session.setId(3L); session.setTenantId(TENANT); session.setFaculty(teacher);
            session.setStatus(AttendanceSession.SessionStatus.FINALIZED);
            session.setStartedAt(java.time.LocalDateTime.now());
            AttendanceRecord absent = record(8L, absentStudent, AttendanceRecord.AttendanceStatus.ABSENT);
            AttendanceRecord present = record(9L, presentStudent, AttendanceRecord.AttendanceStatus.PRESENT);
            absent.setSession(session); present.setSession(session);
            session.setAttendanceRecords(new java.util.HashSet<>(List.of(absent, present)));

            when(sessionRepo.findById(3L)).thenReturn(Optional.of(session));
            when(recordRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(auditRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

            var result = service.bulkCorrect(hod, 3L,
                    List.of(Map.of("recordId", 8L, "status", "present", "reason", "verified on register")),
                    "fallback reason");

            assertEquals(AttendanceRecord.AttendanceStatus.PRESENT, absent.getStatus());
            assertEquals(1, result.get("updated"));
            verify(auditRepo).save(argThat(audit ->
                    "ABSENT".equals(audit.getOldStatus())
                            && "PRESENT".equals(audit.getNewStatus())
                            && audit.getReason() != null && audit.getReason().contains("Bulk correction")));

            session.setStatus(AttendanceSession.SessionStatus.REVIEW_REQUIRED);
            assertThrows(IllegalStateException.class,
                    () -> service.bulkCorrect(hod, 3L,
                            List.of(Map.of("recordId", 9L, "status", "absent")), "reason"));
        });
    }

    @Test
    void settingsValidation() {
        TenantContext.runWithTenant(TENANT, () -> {
            User hod = user(1, User.Role.HOD);
            User student = user(2, User.Role.STUDENT);
            InstitutionSettings saved = new InstitutionSettings();
            when(settingsRepo.findById(TENANT)).thenReturn(Optional.empty());
            when(settingsRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

            assertThrows(IllegalArgumentException.class,
                    () -> service.updateSettings(hod, 0, null, null));
            assertThrows(IllegalArgumentException.class,
                    () -> service.updateSettings(hod, null, new java.math.BigDecimal("101"), null));
            assertThrows(org.springframework.security.access.AccessDeniedException.class,
                    () -> service.updateSettings(student, 8, null, null));

            InstitutionSettings ok = service.updateSettings(hod, 8, new java.math.BigDecimal("65"), true);
            assertEquals(8, ok.getLecturesPerDay());
            assertEquals(0, new java.math.BigDecimal("65").compareTo(ok.getAttendanceWarningPercent()));
        });
    }

    @Test
    void photoWarningsRecordedForOldMissingAndReused() {
        TenantContext.runWithTenant(TENANT, () -> {
            AttendanceSession session = new AttendanceSession();
            session.setId(3L); session.setTenantId(TENANT);
            when(sessionRepo.existsByTenantIdAndFileSha256AndIdNot(TENANT, "abc", 3L)).thenReturn(true);
            when(warningRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

            List<String> reasons = service.recordPhotoWarnings(session, "abc", null, 1L);
            assertTrue(reasons.contains("NO_CAPTURE_TIME"));
            assertTrue(reasons.contains("USED_BEFORE"));
            verify(warningRepo, times(2)).save(any(CapturePhotoWarning.class));
        });
    }
}
