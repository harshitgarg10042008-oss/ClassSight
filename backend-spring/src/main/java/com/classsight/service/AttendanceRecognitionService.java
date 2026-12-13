package com.classsight.service;

import com.classsight.entity.AttendanceRecord;
import com.classsight.entity.AttendanceSession;
import com.classsight.entity.ClassRosterEntry;
import com.classsight.entity.Student;
import com.classsight.repository.AttendanceSessionRepository;
import com.classsight.repository.StudentEnrollmentRepository;
import com.classsight.repository.StudentRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.nio.file.Path;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@SuppressWarnings("null")
public class AttendanceRecognitionService {

    private static final Logger logger = LoggerFactory.getLogger(AttendanceRecognitionService.class);

    private final AttendanceSessionRepository attendanceSessionRepository;
    private final StudentRepository studentRepository;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final String faceServiceUrl;
    private final double distanceThreshold;
    private final boolean edgeCropEnabled;
    private final TimetableService timetableService;
    private final StudentEnrollmentRepository studentEnrollmentRepository;
    private final EmbeddingEncryptionService embeddingEncryption;

    @org.springframework.beans.factory.annotation.Value("${face-service.api-key:}")
    private String faceServiceApiKey;

    @Autowired(required = false)
    private com.classsight.repository.ClassRosterEntryRepository classRosterEntryRepository;

    public AttendanceRecognitionService(
            AttendanceSessionRepository attendanceSessionRepository,
            StudentRepository studentRepository,
            RestTemplate restTemplate,
            ObjectMapper objectMapper,
            @Value("${face-service.url}") String faceServiceUrl,
            @Value("${attendance.recognition.threshold:0.6}") double distanceThreshold,
            @Value("${attendance.recognition.edge-crop-enabled:false}") boolean edgeCropEnabled) {
        this(attendanceSessionRepository, studentRepository, restTemplate, objectMapper,
                faceServiceUrl, distanceThreshold, edgeCropEnabled, null, null, null);
    }

    public AttendanceRecognitionService(
            AttendanceSessionRepository attendanceSessionRepository,
            StudentRepository studentRepository,
            RestTemplate restTemplate,
            ObjectMapper objectMapper,
            @Value("${face-service.url}") String faceServiceUrl,
            @Value("${attendance.recognition.threshold:0.6}") double distanceThreshold,
            @Value("${attendance.recognition.edge-crop-enabled:false}") boolean edgeCropEnabled,
            TimetableService timetableService) {
        this(attendanceSessionRepository, studentRepository, restTemplate, objectMapper,
                faceServiceUrl, distanceThreshold, edgeCropEnabled, timetableService, null, null);
    }

    public AttendanceRecognitionService(
            AttendanceSessionRepository attendanceSessionRepository,
            StudentRepository studentRepository,
            RestTemplate restTemplate,
            ObjectMapper objectMapper,
            @Value("${face-service.url}") String faceServiceUrl,
            @Value("${attendance.recognition.threshold:0.6}") double distanceThreshold,
            @Value("${attendance.recognition.edge-crop-enabled:false}") boolean edgeCropEnabled,
            TimetableService timetableService,
            StudentEnrollmentRepository studentEnrollmentRepository) {
        this(attendanceSessionRepository, studentRepository, restTemplate, objectMapper,
                faceServiceUrl, distanceThreshold, edgeCropEnabled, timetableService,
                studentEnrollmentRepository, null);
    }

    @Autowired
    public AttendanceRecognitionService(
            AttendanceSessionRepository attendanceSessionRepository,
            StudentRepository studentRepository,
            RestTemplate restTemplate,
            ObjectMapper objectMapper,
            @Value("${face-service.url}") String faceServiceUrl,
            @Value("${attendance.recognition.threshold:0.6}") double distanceThreshold,
            @Value("${attendance.recognition.edge-crop-enabled:false}") boolean edgeCropEnabled,
            TimetableService timetableService,
            StudentEnrollmentRepository studentEnrollmentRepository,
            EmbeddingEncryptionService embeddingEncryption) {
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.studentRepository = studentRepository;
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
        this.faceServiceUrl = faceServiceUrl;
        this.distanceThreshold = distanceThreshold;
        this.edgeCropEnabled = edgeCropEnabled;
        this.timetableService = timetableService;
        this.studentEnrollmentRepository = studentEnrollmentRepository;
        this.embeddingEncryption = embeddingEncryption;
    }

    private List<Student> resolveEnrolledStudents(AttendanceSession session) {
        List<Student> classRoster;
        if (studentEnrollmentRepository != null && session.getClassSection() != null && session.getSubject() != null) {
            classRoster = studentEnrollmentRepository
                    .findEnrolledStudents(session.getClassSection().getId(), session.getSubject().getId()).stream()
                    .map(com.classsight.entity.StudentEnrollment::getStudent)
                    .filter(student -> Boolean.TRUE.equals(student.getActive()))
                    .collect(Collectors.toMap(Student::getId, Function.identity(), (first, ignored) -> first,
                            java.util.LinkedHashMap::new)).values().stream().toList();
        } else {
            classRoster = studentRepository.findByClassSectionAndActiveTrue(session.getClassSection());
        }
        List<Student> roster = classRoster.stream().filter(student -> Boolean.TRUE.equals(student.getActive())).toList();
        // When an explicit class roster exists for this section (regular +
        // visiting + lab batches), recognition is limited to that roster.
        if (classRosterEntryRepository != null && session.getClassSection() != null) {
            List<ClassRosterEntry> entries = classRosterEntryRepository
                    .findByClassSection_IdAndActiveTrue(session.getClassSection().getId());
            if (!entries.isEmpty()) {
                java.util.Set<Long> rosterIds = entries.stream()
                        .map(e -> e.getStudent().getId()).collect(Collectors.toSet());
                roster = roster.stream().filter(s -> rosterIds.contains(s.getId())).toList();
            }
        }
        return roster;
    }

    private boolean hasFaceReference(Student student) {
        // B3: a student without ACTIVE consent (never consented, or withdrawn)
        // must never feed the recognition gallery — their embeddings are not
        // decrypted or sent to the face service.
        if (student == null || !student.hasActiveConsent()) {
            return false;
        }
        return !embeddingsFor(student).isEmpty();
    }

    /** Candidates are scoped to this session's subject and omit incomplete biometric records. */
    public List<Student> recognitionCandidatesFor(AttendanceSession session) {
        return resolveEnrolledStudents(session).stream().filter(this::hasFaceReference).toList();
    }

    @Transactional
    public AttendanceSession processCapturedSession(Long sessionId, MultipartFile image) {
        AttendanceSession session = attendanceSessionRepository.findById(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("Session not found with id: " + sessionId));

        session.setStatus(AttendanceSession.SessionStatus.PROCESSING);
        session.setCapturePhase("DETECTING");
        List<Student> enrolledStudents = resolveEnrolledStudents(session);
        if (enrolledStudents.isEmpty()) {
            session.setStatus(AttendanceSession.SessionStatus.FAILED);
            session.setCapturePhase("DONE");
            session.setQualityWarning("No active students are enrolled in the selected class.");
            session.setEndedAt(java.time.LocalDateTime.now());
            return attendanceSessionRepository.save(session);
        }
        Map<Long, Student> studentsById = enrolledStudents.stream()
                .collect(Collectors.toMap(Student::getId, Function.identity()));

        Map<String, Object> recognition = callRecognition(image, enrolledStudents);
        session.setCapturePhase("MATCHING");
        persistRecognitionDiagnostics(session, recognition);
        List<Map<String, Object>> matches = readMatches(recognition);
        Map<String, Object> quality = readQuality(recognition);
        boolean qualityPassed = Boolean.TRUE.equals(quality.get("quality_passed"));
        session.setBlurScore(decimalValue(quality.get("blur_score")));
        session.setBrightnessMean(decimalValue(quality.get("brightness_mean")));
        session.setLivenessScore(decimalValue(quality.get("liveness_score")));
        session.setQualityPassed(qualityPassed);
        List<String> globalQualityWarnings = stringList(quality.get("warnings"));
        session.setQualityWarning(globalQualityWarnings.isEmpty() ? null : String.join("; ", globalQualityWarnings));
        Set<Long> seenStudentIds = new HashSet<>();
        boolean requiresReview = !qualityPassed;
        boolean hasUnmatchedDetections = matches.stream().anyMatch(m -> {
            boolean isMatched = Boolean.TRUE.equals(m.get("matched"));
            Object sid = m.get("student_id");
            return !isMatched || sid == null;
        });

        session.getAttendanceRecords().clear();
        for (Student student : enrolledStudents) {
            Map<String, Object> match = findMatchForStudent(matches, student.getId(), seenStudentIds);
            AttendanceRecord record = new AttendanceRecord();
            record.setSession(session);
            record.setStudent(student);

            if (!hasFaceReference(student)) {
                record.setStatus(AttendanceRecord.AttendanceStatus.REVIEW);
                record.setReviewStatus(AttendanceRecord.ReviewStatus.PENDING);
                record.setRecognitionState("INCOMPLETE");
                record.setQualityWarning("No face data; excluded from recognition. Faculty must confirm attendance.");
                requiresReview = true;
            } else if (match == null) {
                if (!qualityPassed) {
                    record.setStatus(AttendanceRecord.AttendanceStatus.REVIEW);
                    record.setReviewStatus(AttendanceRecord.ReviewStatus.PENDING);
                    record.setRecognitionState("UNKNOWN");
                    record.setQualityWarning(globalQualityWarnings.isEmpty() ? "Image quality degraded"
                            : String.join("; ", globalQualityWarnings));
                    requiresReview = true;
                } else {
                    record.setStatus(AttendanceRecord.AttendanceStatus.REVIEW);
                    record.setReviewStatus(AttendanceRecord.ReviewStatus.PENDING);
                    record.setRecognitionState("ABSENT_CANDIDATE");
                    record.setQualityWarning("Not detected in this capture; faculty must confirm absent or present.");
                    requiresReview = true;
                }
            } else {
                double confidence = numericValue(match.get("confidence_score"));
                double distance = numericValue(match.get("distance"));
                String tier = String.valueOf(match.getOrDefault("tier", ""));
                boolean isAutoTier = "AUTO".equalsIgnoreCase(tier);
                boolean isReviewTier = "REVIEW".equalsIgnoreCase(tier);
                boolean matched = (isAutoTier || (tier.isEmpty() && Boolean.TRUE.equals(match.get("matched"))))
                        && distance < distanceThreshold;
                record.setConfidenceScore(BigDecimal.valueOf(confidence).setScale(4, RoundingMode.HALF_UP));
                record.setFaceSizeRatio(decimalValue(match.get("face_size_ratio")));
                boolean stateRequiresRecapture = "RECAPTURE_REQUIRED"
                        .equals(String.valueOf(match.getOrDefault("recognition_state", "")));
                record.setRecognitionState(String
                        .valueOf(match.getOrDefault("recognition_state", matched ? "RECOGNIZED" : "LOW_CONFIDENCE")));
                List<String> faceWarnings = stringList(match.get("quality_warnings"));
                List<String> warnings = mergeWarnings(globalQualityWarnings, faceWarnings);
                if (!matched) {
                    record.setStatus(AttendanceRecord.AttendanceStatus.REVIEW);
                    record.setReviewStatus(AttendanceRecord.ReviewStatus.PENDING);
                    if (isReviewTier) {
                        record.setRecognitionState("ABSENT_CANDIDATE");
                        record.setQualityWarning("Suggested match requires faculty review (distance=" + String.format(java.util.Locale.US, "%.2f", distance) + ")");
                    } else {
                        record.setQualityWarning(
                                warnings.isEmpty() ? "Low-confidence or unmatched face" : String.join("; ", warnings));
                    }
                    requiresReview = true;
                } else if (!qualityPassed || stateRequiresRecapture) {
                    record.setStatus(AttendanceRecord.AttendanceStatus.REVIEW);
                    record.setReviewStatus(AttendanceRecord.ReviewStatus.PENDING);
                    record.setQualityWarning(String.join("; ", warnings));
                    requiresReview = true;
                } else {
                    record.setStatus(AttendanceRecord.AttendanceStatus.PRESENT);
                    record.setReviewStatus(AttendanceRecord.ReviewStatus.APPROVED);
                    if (!warnings.isEmpty()) {
                        record.setQualityWarning(String.join("; ", warnings));
                    }
                }
            }
            session.getAttendanceRecords().add(record);
        }

        if (hasUnmatchedDetections) {
            requiresReview = true;
        }

        // Keep the local variable explicit: the map is also a guard against an
        // unexpected FastAPI match for a student outside this ClassSection.
        if (studentsById.size() != enrolledStudents.size()) {
            throw new IllegalStateException("Duplicate student IDs found in ClassSection");
        }

        // Attendance never commits without an explicit faculty action, even when all
        // confidence checks pass. TEST sessions remain isolated and non-committing.
        if (session.getSessionType() == AttendanceSession.SessionType.ATTENDANCE) requiresReview = true;
        session.setStatus(requiresReview
                ? AttendanceSession.SessionStatus.REVIEW_REQUIRED
                : AttendanceSession.SessionStatus.FINALIZED);
        if (session.getStatus() == AttendanceSession.SessionStatus.FINALIZED
                || session.getStatus() == AttendanceSession.SessionStatus.REVIEW_REQUIRED) {
            session.setEndedAt(java.time.LocalDateTime.now());
        }
        AttendanceSession saved = attendanceSessionRepository.save(session);
        logger.info("Attendance session {} processed: {} students, status {}, threshold {}",
                sessionId, enrolledStudents.size(), saved.getStatus(), distanceThreshold);
        // Phase 2: mark the linked class session as CONDUCTED when attendance is
        // finalized
        if (timetableService != null
                && saved.getSessionType() == AttendanceSession.SessionType.ATTENDANCE
                && saved.getStatus() == AttendanceSession.SessionStatus.FINALIZED
                && saved.getClassSession() != null) {
            try {
                timetableService.markConducted(saved.getClassSession());
            } catch (Exception e) {
                logger.warn("Could not mark class session {} as CONDUCTED: {}",
                        saved.getClassSession().getId(), e.getMessage());
            }
        }
        return saved;
    }

    /**
     * Applies a recognition response produced by either the synchronous HTTP path
     * or RabbitMQ worker.
     */
    @Transactional
    public AttendanceSession processRecognitionResult(Long sessionId, Map<String, Object> recognition) {
        AttendanceSession session = attendanceSessionRepository.findById(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("Session not found with id: " + sessionId));
        session.setStatus(AttendanceSession.SessionStatus.PROCESSING);
        List<Student> enrolledStudents = resolveEnrolledStudents(session);
        if (enrolledStudents.isEmpty()) {
            session.setStatus(AttendanceSession.SessionStatus.FAILED);
            session.setCapturePhase("DONE");
            session.setQualityWarning("No active students are enrolled in the selected class.");
            session.setEndedAt(java.time.LocalDateTime.now());
            return attendanceSessionRepository.save(session);
        }
        persistRecognitionDiagnostics(session, recognition);
        Map<Long, Student> studentsById = enrolledStudents.stream()
                .collect(Collectors.toMap(Student::getId, Function.identity()));
        List<Map<String, Object>> matches = readMatches(recognition);
        Map<String, Object> quality = readQuality(recognition);
        boolean qualityPassed = Boolean.TRUE.equals(quality.get("quality_passed"));
        session.setBlurScore(decimalValue(quality.get("blur_score")));
        session.setBrightnessMean(decimalValue(quality.get("brightness_mean")));
        session.setLivenessScore(decimalValue(quality.get("liveness_score")));
        session.setQualityPassed(qualityPassed);
        List<String> globalQualityWarnings = stringList(quality.get("warnings"));
        session.setQualityWarning(globalQualityWarnings.isEmpty() ? null : String.join("; ", globalQualityWarnings));
        Set<Long> seenStudentIds = new HashSet<>();
        boolean requiresReview = !qualityPassed;
        boolean hasUnmatchedDetections = matches.stream().anyMatch(m -> {
            boolean isMatched = Boolean.TRUE.equals(m.get("matched"));
            Object sid = m.get("student_id");
            return !isMatched || sid == null;
        });

        session.getAttendanceRecords().clear();
        for (Student student : enrolledStudents) {
            Map<String, Object> match = findMatchForStudent(matches, student.getId(), seenStudentIds);
            AttendanceRecord record = new AttendanceRecord();
            record.setSession(session);
            record.setStudent(student);
            if (!hasFaceReference(student)) {
                record.setStatus(AttendanceRecord.AttendanceStatus.REVIEW);
                record.setReviewStatus(AttendanceRecord.ReviewStatus.PENDING);
                record.setRecognitionState("INCOMPLETE");
                record.setQualityWarning("No face data; excluded from recognition. Faculty must confirm attendance.");
                requiresReview = true;
            } else if (match == null) {
                if (!qualityPassed) {
                    record.setStatus(AttendanceRecord.AttendanceStatus.REVIEW);
                    record.setReviewStatus(AttendanceRecord.ReviewStatus.PENDING);
                    record.setRecognitionState("UNKNOWN");
                    record.setQualityWarning(globalQualityWarnings.isEmpty() ? "Image quality degraded"
                            : String.join("; ", globalQualityWarnings));
                    requiresReview = true;
                } else {
                    record.setStatus(AttendanceRecord.AttendanceStatus.REVIEW);
                    record.setReviewStatus(AttendanceRecord.ReviewStatus.PENDING);
                    record.setRecognitionState("ABSENT_CANDIDATE");
                    record.setQualityWarning("Not detected in this capture; faculty must confirm absent or present.");
                    requiresReview = true;
                }
            } else {
                double confidence = numericValue(match.get("confidence_score"));
                double distance = numericValue(match.get("distance"));
                String tier = String.valueOf(match.getOrDefault("tier", ""));
                boolean isAutoTier = "AUTO".equalsIgnoreCase(tier);
                boolean isReviewTier = "REVIEW".equalsIgnoreCase(tier);
                boolean matched = (isAutoTier || (tier.isEmpty() && Boolean.TRUE.equals(match.get("matched"))))
                        && distance < distanceThreshold;
                record.setConfidenceScore(BigDecimal.valueOf(confidence).setScale(4, RoundingMode.HALF_UP));
                record.setFaceSizeRatio(decimalValue(match.get("face_size_ratio")));
                boolean stateRequiresRecapture = "RECAPTURE_REQUIRED"
                        .equals(String.valueOf(match.getOrDefault("recognition_state", "")));
                record.setRecognitionState(String
                        .valueOf(match.getOrDefault("recognition_state", matched ? "RECOGNIZED" : "LOW_CONFIDENCE")));
                List<String> faceWarnings = stringList(match.get("quality_warnings"));
                List<String> warnings = mergeWarnings(globalQualityWarnings, faceWarnings);
                if (!matched) {
                    record.setStatus(AttendanceRecord.AttendanceStatus.REVIEW);
                    record.setReviewStatus(AttendanceRecord.ReviewStatus.PENDING);
                    if (isReviewTier) {
                        record.setRecognitionState("ABSENT_CANDIDATE");
                        record.setQualityWarning("Suggested match requires faculty review (distance="
                                + String.format(java.util.Locale.US, "%.2f", distance) + ")");
                    } else {
                        record.setQualityWarning(
                                warnings.isEmpty() ? "Low-confidence or unmatched face" : String.join("; ", warnings));
                    }
                    requiresReview = true;
                } else if (!qualityPassed || stateRequiresRecapture) {
                    record.setStatus(AttendanceRecord.AttendanceStatus.REVIEW);
                    record.setReviewStatus(AttendanceRecord.ReviewStatus.PENDING);
                    record.setQualityWarning(String.join("; ", warnings));
                    requiresReview = true;
                } else {
                    record.setStatus(AttendanceRecord.AttendanceStatus.PRESENT);
                    record.setReviewStatus(AttendanceRecord.ReviewStatus.APPROVED);
                    if (!warnings.isEmpty())
                        record.setQualityWarning(String.join("; ", warnings));
                }
            }
            session.getAttendanceRecords().add(record);
        }

        if (hasUnmatchedDetections) {
            requiresReview = true;
        }

        if (studentsById.size() != enrolledStudents.size())
            throw new IllegalStateException("Duplicate student IDs found in ClassSection");
        if (session.getSessionType() == AttendanceSession.SessionType.ATTENDANCE) requiresReview = true;
        session.setStatus(requiresReview ? AttendanceSession.SessionStatus.REVIEW_REQUIRED
                : AttendanceSession.SessionStatus.FINALIZED);
        session.setCapturePhase("DONE");
        session.setEndedAt(java.time.LocalDateTime.now());
        return attendanceSessionRepository.save(session);
    }

    @Transactional
    public AttendanceSession processCapturedSession(Long sessionId, List<MultipartFile> images) {
        if (images == null || images.isEmpty() || images.size() > 3)
            throw new IllegalArgumentException("Capture one to three photos per attendance session");
        if (images.size() == 1) return processCapturedSession(sessionId, images.get(0));
        AttendanceSession session = attendanceSessionRepository.findById(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("Session not found with id: " + sessionId));
        List<Student> roster = resolveEnrolledStudents(session);
        List<Student> candidates = roster.stream().filter(this::hasFaceReference).toList();
        Map<Long, Map<String, Object>> bestByStudent = new java.util.LinkedHashMap<>();
        List<Map<String, Object>> unknown = new java.util.ArrayList<>();
        Map<String, Object> bestQuality = null;
        for (int shotIndex = 0; shotIndex < images.size(); shotIndex++) {
            Map<String, Object> result = callRecognition(images.get(shotIndex), candidates);
            Map<String, Object> quality = readQuality(result);
            boolean qualityPassed = Boolean.TRUE.equals(quality.get("quality_passed"));
            if (bestQuality == null || (qualityPassed && !Boolean.TRUE.equals(bestQuality.get("quality_passed")))) bestQuality = quality;
            for (Map<String, Object> raw : readMatches(result)) {
                Map<String, Object> match = new HashMap<>(raw); match.put("shot_index", shotIndex);
                Object rawId = match.get("student_id");
                if (rawId instanceof Number) {
                    if (!qualityPassed && !bestByStudent.containsKey(Long.valueOf(String.valueOf(rawId)))) continue;
                    Long studentId = Long.valueOf(String.valueOf(rawId));
                    Map<String, Object> previous = bestByStudent.get(studentId);
                    double confidence = numericValue(match.get("confidence_score"));
                    double oldConfidence = previous == null ? -1 : numericValue(previous.get("confidence_score"));
                    if (previous == null || (Boolean.TRUE.equals(match.get("matched")) && !Boolean.TRUE.equals(previous.get("matched")))
                            || (Boolean.TRUE.equals(match.get("matched")) == Boolean.TRUE.equals(previous.get("matched")) && confidence > oldConfidence))
                        bestByStudent.put(studentId, match);
                } else {
                    Object sourceIndex = match.get("face_index");
                    if (sourceIndex instanceof Number number) {
                        match.put("original_face_index", number.intValue());
                        match.put("face_index", shotIndex * 10000 + number.intValue());
                    }
                    unknown.add(match);
                }
            }
        }
        List<Map<String, Object>> mergedMatches = new java.util.ArrayList<>(bestByStudent.values());
        mergedMatches.addAll(unknown);
        Map<String, Object> merged = new HashMap<>();
        merged.put("matches", mergedMatches);
        Map<String, Object> quality = bestQuality == null ? new HashMap<>() : new HashMap<>(bestQuality);
        if (bestQuality == null) quality.put("quality_passed", false);
        merged.put("quality", quality);
        return processRecognitionResult(sessionId, merged);
    }

    public AttendanceSession processCapturedSession(Long sessionId, Path imagePath) {
        return processCapturedSession(sessionId, new DiskMultipartFile(imagePath, "image/jpeg"));
    }

    private Map<String, Object> callRecognition(MultipartFile image, List<Student> enrolledStudents) {
        try {
            List<Map<String, Object>> payload = enrolledStudents.stream().filter(this::hasFaceReference).map(student -> {
                Map<String, Object> item = new HashMap<>();
                item.put("student_id", student.getId());
                item.put("roll_number", student.getRollNumber());
                item.put("embedding", primaryEmbeddingFor(student));
                item.put("embeddings", embeddingsFor(student));
                return item;
            }).filter(item -> item.get("embedding") != null
                    || (item.get("embeddings") instanceof List<?> references && !references.isEmpty())).toList();

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.MULTIPART_FORM_DATA);
            if (faceServiceApiKey != null && !faceServiceApiKey.isBlank()) {
                headers.set("X-Face-Service-Key", faceServiceApiKey);
            }
            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            String originalFilename = image.getOriginalFilename();
            final String filename = (originalFilename != null && !originalFilename.isBlank()) ? originalFilename
                    : "capture.jpg";
            org.springframework.core.io.ByteArrayResource imageResource = new org.springframework.core.io.ByteArrayResource(
                    image.getBytes()) {
                @Override
                public String getFilename() {
                    return filename;
                }
            };
            body.add("image", imageResource);
            body.add("enrolled_students", objectMapper.writeValueAsString(payload));
            // Note: distanceThreshold is a Manhattan (L1) threshold,
            // not a Euclidean threshold.  The face-service uses it as MANHATTAN_THRESHOLD.
            body.add("distance_threshold", String.valueOf(distanceThreshold));
            body.add("edge_crop", "false"); // Haar+FaceNet pipeline always crops; this is kept for API compat
            logger.info("Calling detector+FaceNet+Manhattan recognition: manhattanThreshold={}, enrolled={}",
                    distanceThreshold, payload.size());

            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                    faceServiceUrl + "/recognize",
                    HttpMethod.POST,
                    new HttpEntity<>(body, headers),
                    new ParameterizedTypeReference<>() {
                    });
            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                throw new IllegalStateException("Face service returned " + response.getStatusCode());
            }
            return response.getBody();
        } catch (org.springframework.web.client.HttpStatusCodeException e) {
            String errorBody = e.getResponseBodyAsString();
            logger.error("Face recognition service returned HTTP {}: {}", e.getStatusCode(), errorBody, e);
            throw new IllegalStateException("Face recognition service error (" + e.getStatusCode() + "): " + errorBody,
                    e);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize enrolled face embeddings", e);
        } catch (Exception e) {
            logger.error("Face recognition failed for capture", e);
            throw new IllegalStateException("Face recognition failed: " + e.getMessage(), e);
        }
    }

    /** Resolves a stored embedding reference to plaintext (decrypts ciphertext in memory). */
    private List<Double> resolveReference(com.classsight.entity.StudentFaceEmbedding reference) {
        if (embeddingEncryption != null) {
            return embeddingEncryption.resolveEmbedding(reference);
        }
        return reference == null ? null : reference.getEmbedding();
    }

    private List<Double> primaryEmbeddingFor(Student student) {
        if (embeddingEncryption != null) {
            return embeddingEncryption.resolvePrimaryEmbedding(student);
        }
        return student.getFaceEmbedding();
    }

    private List<List<Double>> embeddingsFor(Student student) {
        List<List<Double>> embeddings = new java.util.ArrayList<>();
        if (student.getFaceEmbeddings() != null) {
            // Prefer new FaceNet (vggface2 128d) embeddings matching Alniemi 2023 paper pipeline
            List<List<Double>> facenetEmbeddings = student.getFaceEmbeddings().stream()
                    .filter(e -> "facenet-vggface2-128d-v1".equalsIgnoreCase(e.getModelVersion()))
                    .map(this::resolveReference)
                    .filter(java.util.Objects::nonNull)
                    .filter(embedding -> embedding.size() == 128)
                    .toList();
            if (!facenetEmbeddings.isEmpty()) {
                return facenetEmbeddings;
            }
            // Fallback to any 128-d embeddings
            student.getFaceEmbeddings().stream()
                    .map(this::resolveReference)
                    .filter(java.util.Objects::nonNull)
                    .filter(embedding -> embedding.size() == 128)
                    .forEach(embeddings::add);
        }
        List<Double> primary = primaryEmbeddingFor(student);
        if (embeddings.isEmpty() && primary != null && primary.size() == 128) {
            embeddings.add(primary);
        }
        return embeddings;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> readQuality(Map<String, Object> recognition) {
        Object rawQuality = recognition.get("quality");
        if (!(rawQuality instanceof Map<?, ?> map)) {
            throw new IllegalStateException("Face service response did not include quality metrics");
        }
        return (Map<String, Object>) map;
    }

    private List<String> stringList(Object value) {
        if (!(value instanceof List<?> list))
            return new java.util.ArrayList<>();
        return list.stream().filter(String.class::isInstance).map(String.class::cast).toList();
    }

    private Double decimalValue(Object value) {
        return value instanceof Number number ? number.doubleValue() : null;
    }

    private List<String> mergeWarnings(List<String> first, List<String> second) {
        java.util.LinkedHashSet<String> unique = new java.util.LinkedHashSet<>(first);
        unique.addAll(second);
        return new java.util.ArrayList<>(unique);
    }

    private List<Map<String, Object>> readMatches(Map<String, Object> recognition) {
        Object rawMatches = recognition.get("matches");
        if (!(rawMatches instanceof List<?>)) {
            throw new IllegalStateException("Face service response did not include matches");
        }

        return ((List<?>) rawMatches).stream()
                .filter(Map.class::isInstance)
                .map(item -> (Map<String, Object>) item)
                .toList();
    }

    private void persistRecognitionDiagnostics(AttendanceSession session, Map<String, Object> recognition) {
        try {
            session.setRecognitionDiagnostics(objectMapper.writeValueAsString(
                    recognition.getOrDefault("matches", List.of())));
            session.setRecognitionTimings(objectMapper.writeValueAsString(
                    recognition.getOrDefault("timings", Map.of())));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not persist recognition diagnostics", e);
        }
    }

    private Map<String, Object> findMatchForStudent(
            List<Map<String, Object>> matches, Long studentId, Set<Long> seenStudentIds) {
        for (Map<String, Object> match : matches) {
            Object rawStudentId = match.get("student_id");
            if (rawStudentId == null) {
                continue;
            }
            long candidateId = ((Number) rawStudentId).longValue();
            if (candidateId == studentId && seenStudentIds.add(studentId)) {
                return match;
            }
        }
        return null;
    }

    public static double parseSecondBestDistance(Object value) {
        if (value == null) {
            return Double.POSITIVE_INFINITY;
        }
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        return Double.POSITIVE_INFINITY;
    }

    private double numericValue(Object value) {
        if (!(value instanceof Number number)) {
            throw new IllegalStateException("Face service returned a match without confidence_score");
        }
        return number.doubleValue();
    }
}
