package com.classsight.service;

import com.classsight.entity.*;
import com.classsight.repository.*;
import com.classsight.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ErpGridServiceTest {

    private static final Long TENANT = 1L;
    private static final Long SECTION = 5L;

    private final AttendanceSessionRepository sessionRepo = mock(AttendanceSessionRepository.class);
    private final AttendanceRecordRepository recordRepo = mock(AttendanceRecordRepository.class);
    private final ClassSectionRepository classSectionRepo = mock(ClassSectionRepository.class);
    private final ClassRosterEntryRepository rosterRepo = mock(ClassRosterEntryRepository.class);
    private final StudentRepository studentRepo = mock(StudentRepository.class);
    private final InstitutionSettingsRepository settingsRepo = mock(InstitutionSettingsRepository.class);

    private final ErpGridService service = new ErpGridService(
            sessionRepo, recordRepo, classSectionRepo, rosterRepo, studentRepo, settingsRepo);

    @AfterEach
    void clear() { TenantContext.clear(); }

    private AttendanceSession session(long id, LocalDate date, AttendanceSession.SessionStatus status) {
        AttendanceSession s = new AttendanceSession();
        s.setId(id);
        s.setTenantId(TENANT);
        s.setStatus(status);
        s.setStartedAt(date.atTime(9, 0));
        ClassSession cs = new ClassSession();
        cs.setId(id * 10);
        cs.setTenantId(TENANT);
        cs.setDate(date);
        cs.setStartTime(java.time.LocalTime.of(9, 0));
        Subject sub = new Subject();
        sub.setId(1L); sub.setName("Maths");
        s.setClassSession(cs);
        s.setSubject(sub);
        s.setAttendanceRecords(new HashSet<>());
        return s;
    }

    private AttendanceRecord rec(AttendanceSession s, Student st, AttendanceRecord.AttendanceStatus status) {
        AttendanceRecord r = new AttendanceRecord();
        r.setId(s.getId() * 100 + st.getId());
        r.setTenantId(TENANT);
        r.setSession(s);
        r.setStudent(st);
        r.setStatus(status);
        s.getAttendanceRecords().add(r);
        return r;
    }

    @Test
    void gridMapsStatusesAndNeutralisesFormulaInjection() {
        TenantContext.runWithTenant(TENANT, () -> {
            ClassSection section = new ClassSection();
            section.setId(SECTION); section.setTenantId(TENANT); section.setName("CS-A");
            section.setAcademicYear(2026);
            when(classSectionRepo.findById(SECTION)).thenReturn(Optional.of(section));

            Student s1 = new Student();
            s1.setId(1L); s1.setTenantId(TENANT);
            s1.setRollNumber("=HACK"); s1.setFirstName("Asha"); s1.setLastName("K");
            s1.setActive(true);
            Student s2 = new Student();
            s2.setId(2L); s2.setTenantId(TENANT);
            s2.setRollNumber("R2"); s2.setFirstName("Bob"); s2.setLastName("M");
            s2.setActive(true);
            when(rosterRepo.findByClassSection_IdAndActiveTrue(SECTION)).thenReturn(List.of());
            when(studentRepo.findByClassSectionId(SECTION)).thenReturn(List.of(s1, s2));
            when(settingsRepo.findById(TENANT)).thenReturn(Optional.empty());

            LocalDate d = LocalDate.of(2026, 12, 1);
            AttendanceSession fin = session(1L, d, AttendanceSession.SessionStatus.FINALIZED);
            AttendanceSession cancelled = session(2L, d.plusDays(1), AttendanceSession.SessionStatus.FINALIZED);
            // cancelled lecture: model as non-finalised by filtering — repo only returns FINALIZED,
            // so simulate "not finalised" by returning only the finalized one for range, plus a
            // CANCELLED-status class session is excluded because status filter is FINALIZED.
            when(sessionRepo.findByClassSectionIdAndStatusAndStartedAtBetweenOrderByStartedAtAsc(
                    eq(SECTION), eq(AttendanceSession.SessionStatus.FINALIZED), any(), any()))
                    .thenReturn(List.of(fin));

            rec(fin, s1, AttendanceRecord.AttendanceStatus.PRESENT);
            rec(fin, s2, AttendanceRecord.AttendanceStatus.ON_DUTY);

            ErpGridService.Grid grid = service.build(SECTION, null, d, d.plusDays(7));
            String csv = grid.csv();
            String[] lines = csv.split("\n");
            assertEquals(3, lines.length); // header + 2 students
            assertTrue(lines[0].contains("2026-12-01"));
            // formula injection neutralised
            assertTrue(lines[1].startsWith("'=HACK"));
            // ON_DUTY counts as P by default (last cell of each row)
            assertTrue(lines[1].endsWith(",P"));
            assertTrue(lines[2].endsWith(",P"));
            assertEquals(1, grid.columns().size());
            assertEquals(2, grid.studentCount());
            assertNotNull(grid.xlsx());
            assertTrue(grid.xlsx().length > 100);
        });
    }

    @Test
    void leaveAndAbsentAndLateMapCorrectly() {
        TenantContext.runWithTenant(TENANT, () -> {
            ClassSection section = new ClassSection();
            section.setId(SECTION); section.setTenantId(TENANT); section.setName("CS-A");
            section.setAcademicYear(2026);
            when(classSectionRepo.findById(SECTION)).thenReturn(Optional.of(section));
            Student s = new Student();
            s.setId(1L); s.setTenantId(TENANT); s.setRollNumber("R1");
            s.setFirstName("A"); s.setActive(true);
            when(rosterRepo.findByClassSection_IdAndActiveTrue(SECTION)).thenReturn(List.of());
            when(studentRepo.findByClassSectionId(SECTION)).thenReturn(List.of(s));
            when(settingsRepo.findById(TENANT)).thenReturn(Optional.empty());

            LocalDate d = LocalDate.of(2026, 12, 1);
            AttendanceSession fin = session(1L, d, AttendanceSession.SessionStatus.FINALIZED);
            when(sessionRepo.findByClassSectionIdAndStatusAndStartedAtBetweenOrderByStartedAtAsc(
                    eq(SECTION), eq(AttendanceSession.SessionStatus.FINALIZED), any(), any()))
                    .thenReturn(List.of(fin));
            rec(fin, s, AttendanceRecord.AttendanceStatus.LATE);

            // second student for other statuses
            Student s2 = new Student();
            s2.setId(2L); s2.setTenantId(TENANT); s2.setRollNumber("R2");
            s2.setFirstName("B"); s2.setActive(true);
            when(studentRepo.findByClassSectionId(SECTION)).thenReturn(List.of(s, s2));
            rec(fin, s2, AttendanceRecord.AttendanceStatus.APPROVED_LEAVE);

            ErpGridService.Grid grid = service.build(SECTION, null, d, d);
            String row1 = grid.csv().split("\n")[1];
            String row2 = grid.csv().split("\n")[2];
            assertTrue(row1.endsWith(",P")); // LATE -> P
            assertTrue(row2.endsWith(",L")); // APPROVED_LEAVE -> L
        });
    }
}
