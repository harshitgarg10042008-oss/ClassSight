package com.classsight.service;

import com.classsight.entity.AttendanceRecord;
import com.classsight.entity.AttendanceSession;
import com.classsight.entity.NotificationPreference;
import com.classsight.entity.Student;
import com.classsight.repository.AttendanceRecordRepository;
import com.classsight.repository.AttendanceSessionRepository;
import com.classsight.repository.NotificationDispatchRepository;
import com.classsight.repository.NotificationPreferenceRepository;
import com.classsight.repository.StudentRepository;
import com.classsight.repository.UserRepository;
import com.classsight.security.TenantContext;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class NotificationGenerationServiceTest {
    private static final Long TENANT_ID = 42L;
    private static final Long STUDENT_ID = 81L;
    private static final String STUDENT_EMAIL = "rtc-notify@example.test";

    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    @Test
    void lowAttendanceQueuesEmailAndOnlyExplicitlyEnabledChannelsAsStubs() {
        NotificationPreferenceRepository preferences = mock(NotificationPreferenceRepository.class);
        NotificationDispatchRepository dispatches = mock(NotificationDispatchRepository.class);
        StudentRepository students = mock(StudentRepository.class);
        UserRepository users = mock(UserRepository.class);
        AttendanceRecordRepository attendance = mock(AttendanceRecordRepository.class);
        AttendanceSessionRepository sessions = mock(AttendanceSessionRepository.class);
        EmailOutboxService outbox = mock(EmailOutboxService.class);
        Clock clock = Clock.fixed(Instant.parse("2026-03-20T10:00:00Z"), ZoneOffset.UTC);

        NotificationPreference preference = new NotificationPreference();
        preference.setLowAttendanceThreshold(new BigDecimal("75.00"));
        preference.setEmailEnabled(true);
        preference.setSmsEnabled(true);
        preference.setWhatsappEnabled(true);
        preference.setDailyTeacherSummaryEnabled(false);

        Student student = new Student();
        student.setId(STUDENT_ID);
        student.setActive(true);
        student.setEmail(STUDENT_EMAIL);

        AttendanceRecord present = new AttendanceRecord();
        present.setStatus(AttendanceRecord.AttendanceStatus.PRESENT);
        AttendanceRecord absent = new AttendanceRecord();
        absent.setStatus(AttendanceRecord.AttendanceStatus.ABSENT);

        when(preferences.findByTenantId(TENANT_ID)).thenReturn(Optional.of(preference));
        when(students.findAll()).thenReturn(List.of(student));
        when(attendance.findFinalizedRecordsForStudent(
                STUDENT_ID, AttendanceSession.SessionStatus.FINALIZED)).thenReturn(List.of(present, absent));
        when(dispatches.existsByStudentIdAndNotificationTypeAndDeliveryDate(
                STUDENT_ID, "LOW_ATTENDANCE", java.time.LocalDate.of(2026, 3, 20))).thenReturn(false);
        when(dispatches.claimStudent(
                TENANT_ID, STUDENT_ID, "LOW_ATTENDANCE", java.time.LocalDate.of(2026, 3, 20))).thenReturn(1);

        NotificationGenerationService service = new NotificationGenerationService(
                preferences, dispatches, students, users, attendance, sessions, outbox, clock);
        service.generateForTenant(TENANT_ID);

        verify(dispatches).claimStudent(
                TENANT_ID, STUDENT_ID, "LOW_ATTENDANCE", java.time.LocalDate.of(2026, 3, 20));
        verify(outbox).enqueue(eq(TENANT_ID), eq(STUDENT_EMAIL), eq("low-attendance-alert"), anyMap(), isNull());
        verify(outbox).enqueueStub(eq(TENANT_ID), eq("SMS"), eq("parent-channel-unconfigured"),
                eq("low-attendance-alert"), anyMap());
        verify(outbox).enqueueStub(eq(TENANT_ID), eq("WHATSAPP"), eq("parent-channel-unconfigured"),
                eq("low-attendance-alert"), anyMap());
        verifyNoInteractions(users, sessions);
        assertFalse(TenantContext.isActive());
    }
}
