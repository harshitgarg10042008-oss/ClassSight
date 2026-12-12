package com.classsight.service;

import com.classsight.entity.AttendanceRecord;
import com.classsight.entity.NotificationPreference;
import com.classsight.entity.Student;
import com.classsight.entity.User;
import com.classsight.repository.AttendanceRecordRepository;
import com.classsight.repository.NotificationDispatchRepository;
import com.classsight.repository.NotificationPreferenceRepository;
import com.classsight.repository.StudentRepository;
import com.classsight.repository.TenantRepository;
import com.classsight.repository.UserRepository;
import com.classsight.security.TenantContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationGenerationService {
    private static final String LOW_ATTENDANCE = "LOW_ATTENDANCE";
    private static final String TEACHER_DAILY_SUMMARY = "TEACHER_DAILY_SUMMARY";

    private final NotificationPreferenceRepository preferences;
    private final NotificationDispatchRepository dispatches;
    private final StudentRepository students;
    private final UserRepository users;
    private final AttendanceRecordRepository attendanceRecords;
    private final com.classsight.repository.AttendanceSessionRepository attendanceSessions;
    private final EmailOutboxService outbox;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.classsight.repository.InstitutionSettingsRepository institutionSettings;

    public NotificationGenerationService(NotificationPreferenceRepository preferences,
                                         NotificationDispatchRepository dispatches,
                                         StudentRepository students, UserRepository users,
                                         AttendanceRecordRepository attendanceRecords,
                                         com.classsight.repository.AttendanceSessionRepository attendanceSessions,
                                         EmailOutboxService outbox, Clock clock) {
        this.preferences = preferences;
        this.dispatches = dispatches;
        this.students = students;
        this.users = users;
        this.attendanceRecords = attendanceRecords;
        this.attendanceSessions = attendanceSessions;
        this.outbox = outbox;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    @Transactional
    public void generateForTenant(Long tenantId) {
        TenantContext.runWithTenant(tenantId, () -> generateBoundTenant(tenantId));
    }

    private void generateBoundTenant(Long tenantId) {
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        NotificationPreference preference = preferences.findByTenantId(tenantId).orElseGet(() -> {
            NotificationPreference created = new NotificationPreference();
            created.setTenantId(tenantId);
            return preferences.save(created);
        });
        BigDecimal threshold = preference.getLowAttendanceThreshold() == null
                ? new BigDecimal("75.00") : preference.getLowAttendanceThreshold();
        // Institution-level warning threshold (admin-configurable, default 65%)
        // takes precedence when the college-flow settings row exists.
        if (institutionSettings != null) {
            var settings = institutionSettings.findById(tenantId).orElse(null);
            if (settings != null && settings.getAttendanceWarningPercent() != null) {
                threshold = settings.getAttendanceWarningPercent();
            }
        }
        for (Student student : students.findAll()) {
            if (!Boolean.TRUE.equals(student.getActive())) continue;
            List<AttendanceRecord> records = attendanceRecords.findFinalizedRecordsForStudent(
                    student.getId(), com.classsight.entity.AttendanceSession.SessionStatus.FINALIZED);
            long total = records.stream().filter(r -> isCountable(r.getStatus())).count();
            if (total == 0) continue;
            long present = records.stream().filter(r -> isPresent(r.getStatus())).count();
            BigDecimal percentage = BigDecimal.valueOf(present * 100.0 / total).setScale(2, RoundingMode.HALF_UP);
            if (percentage.compareTo(threshold) < 0 && !dispatches.existsByStudentIdAndNotificationTypeAndDeliveryDate(
                    student.getId(), LOW_ATTENDANCE, today)) {
                if (!claimStudent(tenantId, student.getId(), LOW_ATTENDANCE, today)) continue;
                Map<String, String> vars = Map.of(
                        "studentId", String.valueOf(student.getId()),
                        "attendancePercentage", percentage.toPlainString(),
                        "threshold", threshold.toPlainString());
                if (Boolean.TRUE.equals(preference.getEmailEnabled()) && student.getEmail() != null && !student.getEmail().isBlank()) {
                    outbox.enqueue(tenantId, student.getEmail(), "low-attendance-alert", vars, null);
                }
                createParentStub(tenantId, preference, "SMS", vars);
                createParentStub(tenantId, preference, "WHATSAPP", vars);
            }
        }

        if (Boolean.TRUE.equals(preference.getDailyTeacherSummaryEnabled())) {
            LocalDate yesterday = today.minusDays(1);
            LocalDateTime start = yesterday.atStartOfDay();
            LocalDateTime end = yesterday.plusDays(1).atStartOfDay();
            List<User> teachers = users.findByTenantIdAndRoleIn(tenantId,
                    List.of(User.Role.TEACHER, User.Role.HOD));
            for (User teacher : teachers) {
                if (teacher.getEmail() == null || teacher.getEmail().isBlank()
                        || dispatches.existsByRecipientUserIdAndNotificationTypeAndDeliveryDate(
                        teacher.getId(), TEACHER_DAILY_SUMMARY, today)) continue;
                if (!claimRecipient(tenantId, teacher.getId(), TEACHER_DAILY_SUMMARY, today)) continue;
                long sessions = attendanceSessions.countByFaculty_IdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                        teacher.getId(), start, end);
                outbox.enqueue(tenantId, teacher.getEmail(), "teacher-daily-summary",
                        Map.of("teacherId", String.valueOf(teacher.getId()), "sessionCount", String.valueOf(sessions),
                                "summaryDate", yesterday.toString()), null);
            }
        }
    }

    private boolean isCountable(AttendanceRecord.AttendanceStatus status) {
        // APPROVED_LEAVE and REVIEW are excluded from the denominator.
        return status == AttendanceRecord.AttendanceStatus.PRESENT
                || status == AttendanceRecord.AttendanceStatus.ABSENT
                || status == AttendanceRecord.AttendanceStatus.LATE
                || status == AttendanceRecord.AttendanceStatus.ON_DUTY;
    }

    private boolean isPresent(AttendanceRecord.AttendanceStatus status) {
        // LATE and ON_DUTY count as attended; APPROVED_LEAVE is excluded upstream.
        return status == AttendanceRecord.AttendanceStatus.PRESENT
                || status == AttendanceRecord.AttendanceStatus.LATE
                || status == AttendanceRecord.AttendanceStatus.ON_DUTY;
    }

    private void createParentStub(Long tenantId, NotificationPreference pref, String channel, Map<String, String> vars) {
        boolean enabled = "SMS".equals(channel) ? Boolean.TRUE.equals(pref.getSmsEnabled())
                : Boolean.TRUE.equals(pref.getWhatsappEnabled());
        if (enabled) outbox.enqueueStub(tenantId, channel, "parent-channel-unconfigured", "low-attendance-alert", vars);
    }

    private boolean claimStudent(Long tenantId, Long studentId, String type, LocalDate date) {
        return dispatches.claimStudent(tenantId, studentId, type, date) == 1;
    }

    private boolean claimRecipient(Long tenantId, Long userId, String type, LocalDate date) {
        return dispatches.claimRecipient(tenantId, userId, type, date) == 1;
    }
}
