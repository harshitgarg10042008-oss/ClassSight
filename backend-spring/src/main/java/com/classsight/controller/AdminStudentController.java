package com.classsight.controller;

import com.classsight.dto.StudentCreateRequest;
import com.classsight.entity.ClassSection;
import com.classsight.entity.Student;
import com.classsight.entity.User;
import com.classsight.repository.ClassSectionRepository;
import com.classsight.repository.StudentRepository;
import com.classsight.repository.UserRepository;
import com.classsight.security.ClientIpResolver;
import com.classsight.service.StudentDataRightsService;
import com.classsight.service.PlanGuard;
import com.classsight.service.WebhookDeliveryService;
import com.classsight.security.TenantContext;
import org.springframework.beans.factory.annotation.Autowired;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/admin/students")
public class AdminStudentController {
    private final StudentRepository studentRepository;
    private final ClassSectionRepository classSectionRepository;
    private final UserRepository userRepository;
    private final StudentDataRightsService dataRightsService;
    private final ClientIpResolver clientIpResolver;
    private final PlanGuard planGuard;

    @Autowired(required = false)
    private WebhookDeliveryService webhookDeliveryService;

    public AdminStudentController(StudentRepository studentRepository,
                                  ClassSectionRepository classSectionRepository,
                                  UserRepository userRepository,
                                  StudentDataRightsService dataRightsService,
                                  ClientIpResolver clientIpResolver,
                                  PlanGuard planGuard) {
        this.studentRepository = studentRepository;
        this.classSectionRepository = classSectionRepository;
        this.userRepository = userRepository;
        this.dataRightsService = dataRightsService;
        this.clientIpResolver = clientIpResolver;
        this.planGuard = planGuard;
    }

    @GetMapping
    public List<com.classsight.dto.StudentResponse> getAllStudents() {
        return studentRepository.findAll().stream().map(com.classsight.dto.StudentResponse::new).toList();
    }

    @PostMapping
    public ResponseEntity<?> createStudent(@Valid @RequestBody StudentCreateRequest request) {
        planGuard.enforceResource("students", "FT03");
        if (studentRepository.existsByRollNumber(request.getRollNumber())) {
            return ResponseEntity.badRequest().body("A student with this roll number already exists");
        }
        ClassSection section = classSectionRepository.findById(request.getClassSectionId()).orElse(null);
        if (section == null) {
            return ResponseEntity.notFound().build();
        }
        Student student = new Student();
        student.setRollNumber(request.getRollNumber());
        student.setFirstName(request.getFirstName());
        student.setLastName(request.getLastName());
        student.setEmail(request.getEmail() == null || request.getEmail().isBlank()
                ? null : request.getEmail().trim().toLowerCase(java.util.Locale.ROOT));
        student.setClassSection(section);
        if (request.getActive() != null) {
            student.setActive(request.getActive());
        }
        return ResponseEntity.ok(studentRepository.save(student));
    }

    /**
     * B3: withdraw biometric consent. Deletes all face embeddings (DB rows +
     * ciphertext columns) and the stored face photo, stamps
     * consent_withdrawn_at and writes a CONSENT_WITHDRAWN audit event.
     * Idempotent; cross-tenant -> 404. INSTITUTION_ADMIN/HOD via /admin/**.
     */
    @PostMapping("/{id}/consent/withdraw")
    public ResponseEntity<?> withdrawConsent(@PathVariable Long id,
                                             Principal principal,
                                             HttpServletRequest request) {
        Student student = dataRightsService.requireStudent(id);
        dataRightsService.withdrawConsent(student, currentUser(principal), clientIp(request), userAgent(request));
        if (webhookDeliveryService != null) {
            webhookDeliveryService.emit(TenantContext.requireTenantId(), "student.consent_withdrawn",
                    Map.of("studentId", student.getId()));
        }
        return ResponseEntity.ok(Map.of(
                "status", "success",
                "studentId", student.getId(),
                "consentWithdrawnAt", student.getConsentWithdrawnAt() != null
                        ? student.getConsentWithdrawnAt().toString() : ""));
    }

    /**
     * B3: record guardian consent for an under-18 student. Record-only — the
     * application makes no legal-compliance claim (see docs/security.md).
     */
    @PostMapping("/{id}/guardian-consent")
    public ResponseEntity<?> recordGuardianConsent(@PathVariable Long id,
                                                   Principal principal,
                                                   HttpServletRequest request) {
        Student student = dataRightsService.requireStudent(id);
        dataRightsService.recordGuardianConsent(student, currentUser(principal), clientIp(request), userAgent(request));
        return ResponseEntity.ok(Map.of(
                "status", "success",
                "studentId", student.getId(),
                "guardianConsentRecorded", Boolean.TRUE.equals(student.getGuardianConsentRecorded()),
                "guardianConsentRecordedAt", student.getGuardianConsentRecordedAt() != null
                        ? student.getGuardianConsentRecordedAt().toString() : ""));
    }

    /**
     * B3: export one student's data as a ZIP of JSON documents (profile,
     * attendance summary, consent history). Contains NO raw embeddings,
     * ciphertext or storage object keys. Writes a STUDENT_EXPORTED audit event.
     */
    @GetMapping("/{id}/export")
    public ResponseEntity<byte[]> exportStudent(@PathVariable Long id,
                                                Principal principal,
                                                HttpServletRequest request) {
        Student student = dataRightsService.requireStudent(id);
        byte[] zip = dataRightsService.exportStudent(student);
        // Audit AFTER a successful build; the export itself is read-only.
        dataRightsService.auditExport(student, currentUser(principal), clientIp(request), userAgent(request));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("student-" + student.getId() + "-export.zip").build().toString())
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(zip);
    }

    /**
     * B3: full student delete — removes the student row plus attendance
     * records, disputes, override audits, leaves, enrollments, face embeddings
     * and the stored face photo. Writes a STUDENT_DELETED audit event.
     * Cross-tenant -> 404.
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteStudent(@PathVariable Long id,
                                           Principal principal,
                                           HttpServletRequest request) {
        Student student = dataRightsService.requireStudent(id);
        Long studentId = student.getId();
        String rollNumber = student.getRollNumber();
        dataRightsService.deleteStudentFully(student, currentUser(principal), clientIp(request), userAgent(request));
        return ResponseEntity.ok(Map.of(
                "status", "success",
                "message", "Student deleted",
                "studentId", studentId,
                "rollNumber", rollNumber));
    }

    private User currentUser(Principal principal) {
        if (principal == null) {
            return null;
        }
        return userRepository.findByUsername(principal.getName()).orElse(null);
    }

    private String clientIp(HttpServletRequest request) {
        return clientIpResolver.resolve(request);
    }

    private String userAgent(HttpServletRequest request) {
        return request != null ? request.getHeader("User-Agent") : null;
    }
}
