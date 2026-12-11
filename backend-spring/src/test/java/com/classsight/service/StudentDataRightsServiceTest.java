package com.classsight.service;

import com.classsight.entity.AttendanceRecord;
import com.classsight.entity.AuthEvent;
import com.classsight.entity.Student;
import com.classsight.entity.StudentFaceEmbedding;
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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class StudentDataRightsServiceTest {

    private StudentRepository studentRepository;
    private StudentFaceEmbeddingRepository faceEmbeddingRepository;
    private AttendanceRecordRepository attendanceRecordRepository;
    private StudentEnrollmentRepository enrollmentRepository;
    private AttendanceDisputeRepository disputeRepository;
    private AttendanceOverrideAuditRepository overrideAuditRepository;
    private StudentLeaveRepository leaveRepository;
    private StorageService storageService;
    private EmbeddingEncryptionService embeddingEncryption;
    private AuthEventService authEventService;
    private StudentDataRightsService service;
    private final ObjectMapper objectMapper = new ObjectMapper()
            .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule());

    @BeforeEach
    void setUp() {
        studentRepository = mock(StudentRepository.class);
        faceEmbeddingRepository = mock(StudentFaceEmbeddingRepository.class);
        attendanceRecordRepository = mock(AttendanceRecordRepository.class);
        enrollmentRepository = mock(StudentEnrollmentRepository.class);
        disputeRepository = mock(AttendanceDisputeRepository.class);
        overrideAuditRepository = mock(AttendanceOverrideAuditRepository.class);
        leaveRepository = mock(StudentLeaveRepository.class);
        storageService = mock(StorageService.class);
        embeddingEncryption = mock(EmbeddingEncryptionService.class);
        authEventService = mock(AuthEventService.class);
        service = new StudentDataRightsService(studentRepository, faceEmbeddingRepository,
                attendanceRecordRepository, enrollmentRepository, disputeRepository,
                overrideAuditRepository, leaveRepository, storageService,
                embeddingEncryption, authEventService, objectMapper);
        TenantContext.clear();
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private Student consentedStudent() {
        Student s = new Student();
        s.setId(42L);
        s.setRollNumber("R42");
        s.setFirstName("Test");
        s.setLastName("Student");
        s.setTenantId(7L);
        s.setConsentGiven(true);
        s.setConsentVersion("v1");
        s.setFacePhotoPath("captures/student-42.jpg");
        StudentFaceEmbedding ref = new StudentFaceEmbedding();
        ref.setStudent(s);
        s.setFaceEmbeddings(new ArrayList<>(List.of(ref)));
        return s;
    }

    private User admin() {
        User u = new User();
        u.setId(9L);
        u.setUsername("admin");
        return u;
    }

    @Test
    void withdrawConsentDeletesEmbeddingsPhotosAndAudits() throws Exception {
        Student s = consentedStudent();
        when(storageService.exists("captures/student-42.jpg")).thenReturn(true);
        TenantContext.set(7L, "INSTITUTION_ADMIN");

        Student result = service.withdrawConsent(s, admin(), "10.0.0.1", "test-agent");

        assertNotNull(result.getConsentWithdrawnAt());
        assertFalse(result.hasActiveConsent());
        verify(faceEmbeddingRepository).deleteByStudent_Id(42L);
        assertTrue(result.getFaceEmbeddings().isEmpty());
        verify(embeddingEncryption).clear(s);
        verify(storageService).delete("captures/student-42.jpg");
        assertNull(result.getFacePhotoPath());
        verify(studentRepository).save(s);
        verify(authEventService).record(eq(7L), eq(9L), eq("admin"),
                eq(AuthEvent.EventType.CONSENT_WITHDRAWN), eq("10.0.0.1"), eq("test-agent"));
    }

    @Test
    void withdrawConsentIsIdempotent() throws Exception {
        Student s = consentedStudent();
        when(storageService.exists(anyString())).thenReturn(false);
        TenantContext.set(7L, "INSTITUTION_ADMIN");

        service.withdrawConsent(s, admin(), null, null);
        java.time.LocalDateTime firstStamp = s.getConsentWithdrawnAt();
        service.withdrawConsent(s, admin(), null, null);

        // Audit + timestamp written only on the first withdrawal.
        assertEquals(firstStamp, s.getConsentWithdrawnAt());
        verify(authEventService, times(1)).record(any(), any(), any(),
                eq(AuthEvent.EventType.CONSENT_WITHDRAWN), any(), any());
        verify(faceEmbeddingRepository, times(2)).deleteByStudent_Id(42L);
    }

    @Test
    void requireStudentReturns404ForCrossTenant() {
        Student s = consentedStudent(); // tenant 7
        when(studentRepository.findById(42L)).thenReturn(Optional.of(s));
        TenantContext.set(99L, "INSTITUTION_ADMIN");

        assertThrows(ResourceNotFoundException.class, () -> service.requireStudent(42L));
    }

    @Test
    void exportContainsProfileAttendanceConsentAndNoEmbeddingMaterial() throws Exception {
        Student s = consentedStudent();
        s.setConsentWithdrawnAt(java.time.LocalDateTime.now().minusDays(1));

        AttendanceRecord record = new AttendanceRecord();
        record.setId(5L);
        com.classsight.entity.AttendanceSession session = new com.classsight.entity.AttendanceSession();
        session.setId(11L);
        record.setSession(session);
        record.setStatus(AttendanceRecord.AttendanceStatus.PRESENT);
        record.setRecognitionState("RECOGNIZED");
        when(attendanceRecordRepository.findByStudent_IdOrderByCreatedAtDesc(42L))
                .thenReturn(List.of(record));

        Map<String, String> zip = unzip(service.exportStudent(s));
        assertTrue(zip.containsKey("profile.json"));
        assertTrue(zip.containsKey("attendance.json"));
        assertTrue(zip.containsKey("consent.json"));

        String all = String.join("\n", zip.values());
        // No biometric material anywhere in the export.
        for (String forbidden : new String[]{"embedding", "ciphertext", "nonce", "keyId", "key_id",
                "sha256", "facePhotoPath", "captures/student-42.jpg"}) {
            assertFalse(all.toLowerCase().contains(forbidden.toLowerCase()),
                    "Export must not contain '" + forbidden + "'");
        }

        JsonNode profile = objectMapper.readTree(zip.get("profile.json"));
        assertEquals("R42", profile.get("rollNumber").asText());
        JsonNode consent = objectMapper.readTree(zip.get("consent.json"));
        assertTrue(consent.get("hasActiveConsent").asBoolean() == false);
        assertNotNull(consent.get("consentWithdrawnAt"));
        JsonNode attendance = objectMapper.readTree(zip.get("attendance.json"));
        assertEquals(1, attendance.size());
        assertEquals("PRESENT", attendance.get(0).get("status").asText());
    }

    @Test
    void deleteStudentFullyPurgesChildrenPhotosAndAudits() throws Exception {
        Student s = consentedStudent();
        when(storageService.exists("captures/student-42.jpg")).thenReturn(true);
        TenantContext.set(7L, "INSTITUTION_ADMIN");
        when(attendanceRecordRepository.deleteByStudent_Id(42L)).thenReturn(3L);
        when(enrollmentRepository.deleteByStudent_Id(42L)).thenReturn(1L);

        service.deleteStudentFully(s, admin(), "10.0.0.1", "ua");

        verify(faceEmbeddingRepository).deleteByStudent_Id(42L);
        verify(embeddingEncryption).clear(s);
        verify(storageService).delete("captures/student-42.jpg");
        verify(attendanceRecordRepository).deleteByStudent_Id(42L);
        verify(disputeRepository).deleteByStudent_Id(42L);
        verify(overrideAuditRepository).deleteByStudent_Id(42L);
        verify(leaveRepository).deleteByStudent_Id(42L);
        verify(enrollmentRepository).deleteByStudent_Id(42L);
        verify(studentRepository).delete(s);
        verify(studentRepository).flush();
        verify(authEventService).record(eq(7L), eq(9L), eq("admin"),
                eq(AuthEvent.EventType.STUDENT_DELETED), any(), any());
    }

    @Test
    void recordGuardianConsentSetsFieldsAndAudits() {
        Student s = consentedStudent();
        TenantContext.set(7L, "INSTITUTION_ADMIN");

        service.recordGuardianConsent(s, admin(), null, null);

        assertTrue(s.getGuardianConsentRecorded());
        assertNotNull(s.getGuardianConsentRecordedAt());
        verify(authEventService).record(eq(7L), eq(9L), eq("admin"),
                eq(AuthEvent.EventType.GUARDIAN_CONSENT_RECORDED), any(), any());
    }

    private Map<String, String> unzip(byte[] zipBytes) throws Exception {
        Map<String, String> entries = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entries.put(entry.getName(), new String(zis.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            }
        }
        return entries;
    }
}
