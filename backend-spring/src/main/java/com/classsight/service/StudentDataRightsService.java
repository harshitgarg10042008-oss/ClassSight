package com.classsight.service;

import com.classsight.entity.AttendanceRecord;
import com.classsight.entity.AuthEvent;
import com.classsight.entity.Student;
import com.classsight.entity.User;
import com.classsight.exception.ResourceNotFoundException;
import com.classsight.repository.AttendanceDisputeRepository;
import com.classsight.repository.AttendanceOverrideAuditRepository;
import com.classsight.repository.AttendanceRecordRepository;
import com.classsight.repository.StudentEnrollmentRepository;
import com.classsight.repository.StudentFaceEmbeddingRepository;
import com.classsight.repository.StudentLeaveRepository;
import com.classsight.repository.StudentRepository;
import com.classsight.security.TenantContext;
import com.classsight.security.TenantGuard;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * B3 student data rights: consent withdrawal, data export and full deletion.
 *
 * Audit events are written to auth_events (the only audit mechanism that exists
 * until the B2 generic audit_log lands); each mutation records the actor, the
 * student roll number in usernameAttempted is NOT used — the actor username is
 * stored and the student id is recoverable from surrounding context. B2 should
 * migrate these to audit_log with entity_type/entity_id.
 */
@Service
public class StudentDataRightsService {

    private static final Logger logger = LoggerFactory.getLogger(StudentDataRightsService.class);
    private static final String CONSENT_VERSION = "v1";

    private final StudentRepository studentRepository;
    private final StudentFaceEmbeddingRepository faceEmbeddingRepository;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final StudentEnrollmentRepository enrollmentRepository;
    private final AttendanceDisputeRepository disputeRepository;
    private final AttendanceOverrideAuditRepository overrideAuditRepository;
    private final StudentLeaveRepository leaveRepository;
    private final StorageService storageService;
    private final EmbeddingEncryptionService embeddingEncryption;
    private final AuthEventService authEventService;
    private final ObjectMapper objectMapper;

    public StudentDataRightsService(StudentRepository studentRepository,
                                    StudentFaceEmbeddingRepository faceEmbeddingRepository,
                                    AttendanceRecordRepository attendanceRecordRepository,
                                    StudentEnrollmentRepository enrollmentRepository,
                                    AttendanceDisputeRepository disputeRepository,
                                    AttendanceOverrideAuditRepository overrideAuditRepository,
                                    StudentLeaveRepository leaveRepository,
                                    StorageService storageService,
                                    EmbeddingEncryptionService embeddingEncryption,
                                    AuthEventService authEventService,
                                    ObjectMapper objectMapper) {
        this.studentRepository = studentRepository;
        this.faceEmbeddingRepository = faceEmbeddingRepository;
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.disputeRepository = disputeRepository;
        this.overrideAuditRepository = overrideAuditRepository;
        this.leaveRepository = leaveRepository;
        this.storageService = storageService;
        this.embeddingEncryption = embeddingEncryption;
        this.authEventService = authEventService;
        this.objectMapper = objectMapper;
    }

    /**
     * Loads a student for an admin data-rights operation. Cross-tenant lookups
     * surface as 404 (ResourceNotFoundException), never 403.
     */
    @Transactional(readOnly = true)
    public Student requireStudent(Long studentId) {
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found"));
        TenantGuard.requireSameTenant(student.getTenantId(), "Student");
        return student;
    }

    /**
     * Withdraws biometric consent: stamps consent_withdrawn_at, deletes every
     * student_face_embeddings row, clears the legacy primary embedding
     * ciphertext columns and removes the stored face photo object. Idempotent —
     * a second call is a no-op that still returns the student.
     */
    @Transactional
    public Student withdrawConsent(Student student, User actor, String ip, String userAgent) {
        Long studentId = student.getId();
        boolean firstWithdrawal = student.getConsentWithdrawnAt() == null;
        if (firstWithdrawal) {
            student.setConsentWithdrawnAt(LocalDateTime.now());
        }

        // Delete ALL embedding rows + legacy ciphertext columns.
        faceEmbeddingRepository.deleteByStudent_Id(studentId);
        if (student.getFaceEmbeddings() != null) {
            student.getFaceEmbeddings().clear();
        }
        embeddingEncryption.clear(student);

        deleteFacePhotoObject(student);
        studentRepository.save(student);

        if (firstWithdrawal) {
            recordAudit(actor, AuthEvent.EventType.CONSENT_WITHDRAWN, student, ip, userAgent);
            logger.info("Consent withdrawn for student {} (id={}) by {}", student.getRollNumber(), studentId,
                    actor != null ? actor.getUsername() : "system");
        }
        return student;
    }

    /** Writes the STUDENT_EXPORTED audit event after a successful export build. */
    @Transactional
    public void auditExport(Student student, User actor, String ip, String userAgent) {
        recordAudit(actor, AuthEvent.EventType.STUDENT_EXPORTED, student, ip, userAgent);
    }

    /** Records guardian consent for under-18 students (record-only; no compliance claim). */
    @Transactional
    public Student recordGuardianConsent(Student student, User actor, String ip, String userAgent) {
        student.setGuardianConsentRecorded(true);
        student.setGuardianConsentRecordedAt(LocalDateTime.now());
        studentRepository.save(student);
        recordAudit(actor, AuthEvent.EventType.GUARDIAN_CONSENT_RECORDED, student, ip, userAgent);
        return student;
    }

    /**
     * Builds the student data export as a ZIP of JSON documents. Contains
     * profile fields, an attendance-record summary and the consent history —
     * NEVER raw embeddings, ciphertext, nonces, key ids or storage object keys.
     */
    @Transactional(readOnly = true)
    public byte[] exportStudent(Student student) {
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(buffer)) {
                zip.putNextEntry(new ZipEntry("profile.json"));
                zip.write(objectMapper.writerWithDefaultPrettyPrinter()
                        .writeValueAsBytes(profileExport(student)));
                zip.closeEntry();

                zip.putNextEntry(new ZipEntry("attendance.json"));
                zip.write(objectMapper.writerWithDefaultPrettyPrinter()
                        .writeValueAsBytes(attendanceExport(student)));
                zip.closeEntry();

                zip.putNextEntry(new ZipEntry("consent.json"));
                zip.write(objectMapper.writerWithDefaultPrettyPrinter()
                        .writeValueAsBytes(consentExport(student)));
                zip.closeEntry();
            }
            return buffer.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not build student export", e);
        }
    }

    /**
     * Full student delete: removes attendance records, disputes, override
     * audits, leaves, enrollments and face-embedding rows, deletes the stored
     * face photo object, then deletes the student row itself.
     */
    @Transactional
    public void deleteStudentFully(Student student, User actor, String ip, String userAgent) {
        Long studentId = student.getId();
        String rollNumber = student.getRollNumber();

        // Purge biometric material first (same path as consent withdrawal).
        faceEmbeddingRepository.deleteByStudent_Id(studentId);
        embeddingEncryption.clear(student);
        deleteFacePhotoObject(student);

        // Child rows with hard FKs to students(id).
        attendanceRecordRepository.deleteByStudent_Id(studentId);
        disputeRepository.deleteByStudent_Id(studentId);
        overrideAuditRepository.deleteByStudent_Id(studentId);
        leaveRepository.deleteByStudent_Id(studentId);
        enrollmentRepository.deleteByStudent_Id(studentId);

        studentRepository.delete(student);
        studentRepository.flush();

        recordAudit(actor, AuthEvent.EventType.STUDENT_DELETED, rollNumber, studentId, ip, userAgent);
        logger.info("Student {} (id={}) fully deleted by {}", rollNumber, studentId,
                actor != null ? actor.getUsername() : "system");
    }

    // ------------------------------------------------------------------

    private void deleteFacePhotoObject(Student student) {
        String path = student.getFacePhotoPath();
        if (path == null || path.isBlank()) {
            return;
        }
        try {
            if (storageService.exists(path)) {
                storageService.delete(path);
            }
        } catch (IOException | RuntimeException e) {
            // A missing/unreachable object must not block the data-rights action.
            logger.warn("Could not delete face photo object for student {}: {}", student.getId(), e.getMessage());
        }
        student.setFacePhotoPath(null);
    }

    private void recordAudit(User actor, AuthEvent.EventType type, Student student, String ip, String userAgent) {
        recordAudit(actor, type, student.getRollNumber(), student.getId(), ip, userAgent);
    }

    private void recordAudit(User actor, AuthEvent.EventType type, String rollNumber, Long studentId,
                             String ip, String userAgent) {
        Long tenantId = TenantContext.getCurrentTenantId();
        authEventService.record(tenantId,
                actor != null ? actor.getId() : null,
                actor != null ? actor.getUsername() : "system",
                type, ip, userAgent);
        logger.debug("Audit {} for student {} (id={}) tenant={}", type, rollNumber, studentId, tenantId);
    }

    private Map<String, Object> profileExport(Student student) {
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("id", student.getId());
        profile.put("rollNumber", student.getRollNumber());
        profile.put("firstName", student.getFirstName());
        profile.put("lastName", student.getLastName());
        profile.put("dateOfBirth", student.getDateOfBirth());
        profile.put("active", student.getActive());
        profile.put("classSectionId", student.getClassSection() != null ? student.getClassSection().getId() : null);
        profile.put("createdAt", student.getCreatedAt());
        profile.put("updatedAt", student.getUpdatedAt());
        // Deliberately NO faceEmbedding*/embedding* fields, ciphertext, nonce,
        // key id, sha256 or storage object keys.
        return profile;
    }

    private List<Map<String, Object>> attendanceExport(Student student) {
        return attendanceRecordRepository.findByStudent_IdOrderByCreatedAtDesc(student.getId()).stream()
                .map(this::recordSummary)
                .toList();
    }

    private Map<String, Object> recordSummary(AttendanceRecord record) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("id", record.getId());
        summary.put("sessionId", record.getSession() != null ? record.getSession().getId() : null);
        summary.put("status", record.getStatus() != null ? record.getStatus().name() : null);
        summary.put("reviewStatus", record.getReviewStatus() != null ? record.getReviewStatus().name() : null);
        summary.put("recognitionState", record.getRecognitionState());
        summary.put("qualityWarning", record.getQualityWarning());
        summary.put("createdAt", record.getCreatedAt());
        return summary;
    }

    private Map<String, Object> consentExport(Student student) {
        Map<String, Object> consent = new LinkedHashMap<>();
        consent.put("consentGiven", student.getConsentGiven());
        consent.put("consentedAt", student.getConsentedAt());
        consent.put("consentGivenAt", student.getConsentGivenAt());
        consent.put("consentVersion", student.getConsentVersion());
        consent.put("consentWithdrawnAt", student.getConsentWithdrawnAt());
        consent.put("hasActiveConsent", student.hasActiveConsent());
        consent.put("guardianConsentRecorded", student.getGuardianConsentRecorded());
        consent.put("guardianConsentRecordedAt", student.getGuardianConsentRecordedAt());
        consent.put("note", "Legacy consent columns (consented_at/consented_by) are retained for audit history.");
        return consent;
    }
}
