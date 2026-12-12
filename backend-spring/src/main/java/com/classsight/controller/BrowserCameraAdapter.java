package com.classsight.controller;

import com.classsight.entity.AttendanceSession;
import com.classsight.entity.Camera;
import com.classsight.entity.ClassSection;
import com.classsight.entity.FacultySubjectAssignment;
import com.classsight.entity.Room;
import com.classsight.entity.Subject;
import com.classsight.entity.User;
import com.classsight.repository.CameraRepository;
import com.classsight.repository.ClassSectionRepository;
import com.classsight.repository.FacultySubjectAssignmentRepository;
import com.classsight.repository.RoomRepository;
import com.classsight.repository.SubjectRepository;
import com.classsight.repository.UserRepository;
import com.classsight.service.AttendanceSessionService;
import com.classsight.service.DiskMultipartFile;
import com.classsight.service.RtspCameraAdapter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.nio.file.Path;

@RestController
@RequestMapping("/capture")
public class BrowserCameraAdapter {

    private static final Logger logger = LoggerFactory.getLogger(BrowserCameraAdapter.class);

    @Autowired
    private AttendanceSessionService attendanceSessionService;

    @Autowired
    private com.classsight.service.AttendanceRecognitionService attendanceRecognitionService;

    @Autowired
    private com.classsight.service.StorageService capturePhotoStorageService;

    @Autowired
    private com.classsight.service.AsyncRecognitionService asyncRecognitionService;

    @Value("${attendance.recognition.mode:sync}")
    private String recognitionMode;

    @Autowired
    private FacultySubjectAssignmentRepository assignmentRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private CameraRepository cameraRepository;

    @Autowired
    private SubjectRepository subjectRepository;

    @Autowired
    private ClassSectionRepository classSectionRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RtspCameraAdapter rtspCameraAdapter;

    @Autowired
    private com.classsight.service.ImageUploadValidator imageUploadValidator;

    @Autowired(required = false)
    private com.classsight.repository.ClassSessionRepository classSessionRepository;

    @Autowired(required = false)
    private com.classsight.service.CollegeFlowService collegeFlowService;

    @PostMapping(consumes = "multipart/form-data")
    public ResponseEntity<Map<String, Object>> uploadCaptureMultipart(
            @RequestParam("image") MultipartFile image,
            @RequestParam(value = "additionalImages", required = false) List<MultipartFile> additionalImages,
            @RequestParam(value = "roomId", required = false) Long roomId,
            @RequestParam(value = "cameraId", required = false) Long cameraId,
            @RequestParam(value = "assignmentId", required = false) Long assignmentId,
            @RequestParam(value = "classSessionId", required = false) Long classSessionId,
            @RequestParam(value = "sessionType", defaultValue = "ATTENDANCE") AttendanceSession.SessionType sessionType,
            @RequestParam(value = "captureTime", required = false) String captureTime,
            org.springframework.security.core.Authentication authentication) {
        
        logger.info("Received capture via multipart. Size: {} bytes, ContentType: {}, RoomId: {}, CameraId: {}, AssignmentId: {}, ClassSessionId: {}", 
                image.getSize(), image.getContentType(), roomId, cameraId, assignmentId, classSessionId);
        
        try {
            imageUploadValidator.validate(image);
            List<MultipartFile> images = new java.util.ArrayList<>(); images.add(image);
            if (additionalImages != null) images.addAll(additionalImages);
            if (images.size() > 3) return ResponseEntity.badRequest().body(Map.of("error", "A session accepts at most three photos"));
            for (MultipartFile shot : images) imageUploadValidator.validate(shot);
            // Extract faculty from authentication
            UserDetails userDetails = (UserDetails) authentication.getPrincipal();
            User faculty = userRepository.findByUsername(userDetails.getUsername())
                    .orElseThrow(() -> new RuntimeException("Faculty user not found"));
            
            logger.info("Extracted faculty: {} (ID: {})", faculty.getUsername(), faculty.getId());
            
            // Create AttendanceSession with OPEN status
            if (roomId != null && cameraId != null && assignmentId != null) {
                Optional<FacultySubjectAssignment> assignmentOpt = assignmentRepository.findById(assignmentId);
                Optional<Room> roomOpt = roomRepository.findById(roomId);
                Optional<Camera> cameraOpt = cameraRepository.findById(cameraId);
                
                logger.info("Assignment found: {}, Room found: {}, Camera found: {}", 
                        assignmentOpt.isPresent(), roomOpt.isPresent(), cameraOpt.isPresent());
                
                if (assignmentOpt.isEmpty() || roomOpt.isEmpty() || cameraOpt.isEmpty()) {
                    logger.error("Invalid context: assignment={}, room={}, camera={}", 
                            assignmentOpt.isPresent(), roomOpt.isPresent(), cameraOpt.isPresent());
                    return ResponseEntity.notFound().build();
                }
                
                FacultySubjectAssignment assignment = assignmentOpt.get();
                Room room = roomOpt.get();
                Camera camera = cameraOpt.get();
                Subject subject = assignment.getSubject();
                ClassSection classSection = assignment.getClassSection();
                byte[] imageBytes = image.getBytes();
                Optional<AttendanceSession> duplicate = attendanceSessionService.findRecentDuplicate(faculty, imageBytes, room, camera, subject, classSection);
                if (duplicate.isPresent()) {
                    AttendanceSession existing = duplicate.get();
                    Map<String, Object> duplicateResponse = new HashMap<>();
                    duplicateResponse.put("status", "success");
                    duplicateResponse.put("duplicate", true);
                    duplicateResponse.put("message", "Identical capture already submitted recently");
                    duplicateResponse.put("sessionId", existing.getId());
                    duplicateResponse.put("sessionStatus", existing.getStatus().toString());
                    duplicateResponse.put("reviewUrl", "/api/attendance-sessions/" + existing.getId() + "/review");
                    return ResponseEntity.ok(duplicateResponse);
                }
                
                logger.info("Creating session with faculty ID: {}, room ID: {}, camera ID: {}, subject ID: {}, class ID: {}", 
                        faculty.getId(), room.getId(), camera.getId(), subject.getId(), classSection.getId());
                
                // Create session with OPEN status
                AttendanceSession session = attendanceSessionService.createSession(
                        faculty, room, camera, subject, classSection, sessionType);
                attendanceSessionService.setCaptureFingerprint(session.getId(),
                        attendanceSessionService.captureFingerprint(faculty, room, camera, subject, classSection, imageBytes));
                
                logger.info("Created AttendanceSession with ID: {}, Status: OPEN", session.getId());
                
                // Phase 2/3: Link to ClassSession if available
                if (classSessionRepository != null) {
                    com.classsight.entity.ClassSession linkedClassSession = null;
                    if (classSessionId != null) {
                        linkedClassSession = classSessionRepository.findById(classSessionId).orElse(null);
                        if (linkedClassSession == null) {
                            return ResponseEntity.notFound().build();
                        }
                    } else {
                        List<com.classsight.entity.ClassSession> matches = classSessionRepository.findMatchingSessionsForCapture(
                                java.time.LocalDate.now(), faculty.getId(), subject.getId(), room.getId());
                        if (!matches.isEmpty()) {
                            linkedClassSession = matches.get(0);
                        }
                    }
                    if (linkedClassSession != null) {
                        attendanceSessionService.linkClassSession(session.getId(), linkedClassSession);
                        logger.info("Linked AttendanceSession {} to ClassSession {}", session.getId(), linkedClassSession.getId());
                    }
                }
                
                // Persist the original bytes before recognition so review can render
                // the exact captured image after this request completes.
                List<String> capturedPhotoPaths = new java.util.ArrayList<>();
                for (MultipartFile shot : images) capturedPhotoPaths.add(capturePhotoStorageService.store(session.getId(), shot));
                String capturedPhotoPath = capturedPhotoPaths.get(0);
                attendanceSessionService.setCapturedPhotoPath(session.getId(), capturedPhotoPath);
                attendanceSessionService.setCapturedPhotoPaths(session.getId(), capturedPhotoPaths);

                // Phase 3: record photo-provenance warnings (old/missing capture
                // time, reused file hash). Warnings never block the capture.
                List<String> photoWarnings = List.of();
                if (collegeFlowService != null) {
                    String sha = com.classsight.service.CollegeFlowService.sha256Hex(imageBytes);
                    attendanceSessionService.setFileSha256(session.getId(), sha);
                    java.time.LocalDateTime captureTs = null;
                    if (captureTime != null && !captureTime.isBlank()) {
                        try {
                            captureTs = java.time.LocalDateTime.parse(captureTime);
                        } catch (Exception ignored) {
                            captureTs = null;
                        }
                    }
                    photoWarnings = collegeFlowService.recordPhotoWarnings(session, sha, captureTs, faculty.getId());
                }

                attendanceSessionService.transitionToCaptured(session.getId());
                logger.info("Transitioned session {} to CAPTURED; photo stored at {}", session.getId(), capturedPhotoPath);
                
                AttendanceSession processedSession;
                if ("async".equalsIgnoreCase(recognitionMode) && images.size() == 1) {
                    asyncRecognitionService.enqueue(session.getId(), capturedPhotoPath);
                    processedSession = attendanceSessionService.getSessionById(session.getId()).orElseThrow();
                    logger.info("Queued session {} for asynchronous recognition", session.getId());
                } else {
                    // The uploaded image is still available here, so process it before
                    // returning and persist one AttendanceRecord per enrolled student.
                    processedSession = attendanceRecognitionService.processCapturedSession(session.getId(), images);
                    logger.info("Processed session {} with status {}", processedSession.getId(), processedSession.getStatus());
                }

                Map<String, Object> response = new HashMap<>();
                response.put("status", "success");
                response.put("message", "Image recognized and attendance records created successfully");
                response.put("sessionId", processedSession.getId());
                response.put("sessionStatus", processedSession.getStatus().toString());
                response.put("attendanceRecordCount", processedSession.getAttendanceRecords().size());
                response.put("capturedPhotoPath", processedSession.getCapturedPhotoPath());
                response.put("reviewUrl", "/api/attendance-sessions/" + processedSession.getId() + "/review");
                response.put("captureCount", images.size());
                if (!photoWarnings.isEmpty()) response.put("photoWarnings", photoWarnings);
                response.put("size", image.getSize());
                response.put("contentType", image.getContentType());
                
                return ResponseEntity.ok(response);
            } else {
                // Fallback: just receive image without session creation
                Map<String, Object> response = new HashMap<>();
                response.put("status", "success");
                response.put("message", "Image received via multipart successfully (no session created)");
                response.put("captureCount", images.size());
                response.put("size", image.getSize());
                response.put("contentType", image.getContentType());
                
                return ResponseEntity.ok(response);
            }
        } catch (com.classsight.service.PlanViolationException e) {
            return ResponseEntity.status(403).body(planError(e));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            logger.error("Error processing capture", e);
            return ResponseEntity.internalServerError().body(Map.of("error", "Failed to process capture"));
        }

    }

    private Map<String, Object> planError(com.classsight.service.PlanViolationException e) {
        Map<String, Object> error = new HashMap<>();
        error.put("code", e.getCode());
        error.put("key", e.getKey());
        error.put("limit", e.getLimit());
        return error;
    }

    @PostMapping(value = "/from-camera", consumes = "application/json")
    public ResponseEntity<Map<String, Object>> captureFromCamera(@RequestBody Map<String, Long> payload, Authentication authentication) {
        try {
            Long roomId = payload.get("roomId");
            Long cameraId = payload.get("cameraId");
            Long assignmentId = payload.get("assignmentId");
            if (roomId == null || cameraId == null || assignmentId == null) return ResponseEntity.badRequest().body(Map.of("error", "roomId, cameraId, and assignmentId are required"));
            UserDetails userDetails = (UserDetails) authentication.getPrincipal();
            User faculty = userRepository.findByUsername(userDetails.getUsername()).orElseThrow(() -> new RuntimeException("Faculty user not found"));
            FacultySubjectAssignment assignment = assignmentRepository.findById(assignmentId).orElse(null);
            Room room = roomRepository.findById(roomId).orElse(null);
            Camera camera = cameraRepository.findById(cameraId).orElse(null);
            if (assignment == null || room == null || camera == null) return ResponseEntity.notFound().build();
            RtspCameraAdapter.FrameResult frame = rtspCameraAdapter.captureFrame(cameraId);
            if (!frame.success()) return ResponseEntity.status(502).body(Map.of("error", frame.message(), "cameraId", cameraId, "latencyMs", frame.latencyMs()));
            DiskMultipartFile diskFrame = new DiskMultipartFile(Path.of(frame.path()), "image/jpeg");
            byte[] frameBytes = diskFrame.getBytes();
            Optional<AttendanceSession> duplicate = attendanceSessionService.findRecentDuplicate(faculty, frameBytes, room, camera, assignment.getSubject(), assignment.getClassSection());
            if (duplicate.isPresent()) {
                AttendanceSession existing = duplicate.get();
                return ResponseEntity.ok(Map.of("status", "success", "duplicate", true,
                        "message", "Identical camera frame already submitted recently",
                        "sessionId", existing.getId(), "sessionStatus", existing.getStatus().toString(),
                        "reviewUrl", "/api/attendance-sessions/" + existing.getId() + "/review"));
            }
            AttendanceSession session = attendanceSessionService.createSession(faculty, room, camera, assignment.getSubject(), assignment.getClassSection());
            attendanceSessionService.setCaptureFingerprint(session.getId(), attendanceSessionService.captureFingerprint(faculty, room, camera, assignment.getSubject(), assignment.getClassSection(), frameBytes));
            String capturedPhotoPath = capturePhotoStorageService.store(session.getId(), diskFrame);
            attendanceSessionService.setCapturedPhotoPath(session.getId(), capturedPhotoPath);
            attendanceSessionService.transitionToCaptured(session.getId());
            AttendanceSession processed;
            if ("async".equalsIgnoreCase(recognitionMode)) {
                asyncRecognitionService.enqueue(session.getId(), capturedPhotoPath);
                processed = attendanceSessionService.getSessionById(session.getId()).orElseThrow();
            } else {
                processed = attendanceRecognitionService.processCapturedSession(session.getId(), diskFrame);
            }
            Map<String, Object> response = new HashMap<>();
            response.put("status", "success");
            response.put("source", "RTSP_ADAPTER");
            response.put("sessionId", processed.getId());
            response.put("sessionStatus", processed.getStatus().toString());
            response.put("attendanceRecordCount", processed.getAttendanceRecords().size());
            response.put("capturedPhotoPath", processed.getCapturedPhotoPath());
            response.put("frameWidth", frame.width());
            response.put("frameHeight", frame.height());
            response.put("frameBytes", frame.bytes());
            response.put("frameLatencyMs", frame.latencyMs());
            response.put("reviewUrl", "/api/attendance-sessions/" + processed.getId() + "/review");
            return ResponseEntity.ok(response);
        } catch (com.classsight.service.PlanViolationException e) {
            return ResponseEntity.status(403).body(planError(e));
        } catch (Exception e) {
            logger.error("Error processing camera-sourced capture", e);
            return ResponseEntity.internalServerError().body(Map.of("error", "Failed to process camera capture: " + e.getMessage()));
        }
    }

    @PostMapping(consumes = "application/json")
    public ResponseEntity<Map<String, Object>> uploadCaptureBase64(@RequestBody Map<String, String> payload) {
        String base64Image = payload.get("image");
        if (base64Image == null || base64Image.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Missing image data"));
        }
        
        logger.info("Received capture via base64 JSON. Length: {} chars", base64Image.length());
        
        Map<String, Object> response = new HashMap<>();
        response.put("status", "success");
        response.put("message", "Image received via base64 successfully");
        response.put("length", base64Image.length());
        
        return ResponseEntity.ok(response);
    }
}
