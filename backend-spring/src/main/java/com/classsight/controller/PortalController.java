package com.classsight.controller;

import com.classsight.entity.User;
import com.classsight.security.TenantContext;
import com.classsight.service.StudentPortalClaimService;
import com.classsight.repository.UserRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/portal")
public class PortalController {
    private final StudentPortalController studentPortal;
    private final StudentPortalClaimService claimService;
    private final UserRepository userRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.classsight.service.PlanGuard planGuard;

    private void requireParentPortalFeature() {
        if (planGuard != null) planGuard.requireFeature("FT22");
    }

    public PortalController(StudentPortalController studentPortal, StudentPortalClaimService claimService,
                            UserRepository userRepository) {
        this.studentPortal = studentPortal;
        this.claimService = claimService;
        this.userRepository = userRepository;
    }

    @GetMapping("/student/profile")
    public ResponseEntity<?> studentProfile(@RequestParam(required = false) String rollNumber,
                                            @AuthenticationPrincipal UserDetails principal) {
        requireRole(principal, User.Role.STUDENT);
        return studentPortal.getProfile(null, principal);
    }

    @GetMapping("/student/attendance")
    public ResponseEntity<?> studentAttendance(@RequestParam(required = false) Long subjectId,
                                               @AuthenticationPrincipal UserDetails principal) {
        requireRole(principal, User.Role.STUDENT);
        return studentPortal.getAttendanceHistory(null, subjectId, principal);
    }

    @GetMapping("/student/summary")
    public ResponseEntity<?> studentSummary(@AuthenticationPrincipal UserDetails principal) {
        requireRole(principal, User.Role.STUDENT);
        return studentPortal.getAttendanceSummary(null, principal);
    }

    @GetMapping("/student/timetable")
    public ResponseEntity<?> studentTimetable(@AuthenticationPrincipal UserDetails principal) {
        requireRole(principal, User.Role.STUDENT);
        return studentPortal.getStudentTimetable(null, principal);
    }

    @GetMapping("/student/disputes")
    public ResponseEntity<?> studentDisputes(@AuthenticationPrincipal UserDetails principal) {
        requireRole(principal, User.Role.STUDENT);
        return studentPortal.getMyDisputes(null, principal);
    }

    @PostMapping("/student/disputes")
    public ResponseEntity<?> createStudentDispute(@RequestBody Map<String, Object> body,
                                                  @AuthenticationPrincipal UserDetails principal) {
        requireRole(principal, User.Role.STUDENT);
        return studentPortal.raiseDisputeBySession(body, principal);
    }

    @GetMapping("/student/leaves")
    public ResponseEntity<?> studentLeaves(@AuthenticationPrincipal UserDetails principal) {
        requireRole(principal, User.Role.STUDENT);
        return studentPortal.getMyLeaves(null, principal);
    }

    @PostMapping("/student/leaves")
    public ResponseEntity<?> createStudentLeave(@RequestBody Map<String, Object> body,
                                                @AuthenticationPrincipal UserDetails principal) {
        requireRole(principal, User.Role.STUDENT);
        return studentPortal.applyLeave(null, body, principal);
    }

    @PostMapping("/claims")
    public ResponseEntity<?> requestClaim(@RequestBody StudentPortalClaimService.ClaimRequest body,
                                          @AuthenticationPrincipal UserDetails principal) {
        User user = requireRole(principal, User.Role.STUDENT);
        return ResponseEntity.status(201).body(claimService.request(user, body));
    }

    @GetMapping("/parent/students")
    public List<Map<String, Object>> parentStudents(@AuthenticationPrincipal UserDetails principal) {
        requireParentPortalFeature();
        User parent = requireRole(principal, User.Role.PARENT);
        return claimService.parentStudents(parent.getId(), parent.getTenantId());
    }

    @GetMapping("/parent/students/{studentId}/summary")
    public Map<String, Object> parentSummary(@PathVariable Long studentId, @AuthenticationPrincipal UserDetails principal) {
        requireParentPortalFeature();
        User parent = requireRole(principal, User.Role.PARENT);
        return claimService.parentSummary(parent.getId(), parent.getTenantId(), studentId);
    }

    @GetMapping("/parent/students/{studentId}/alerts")
    public List<Map<String, Object>> parentAlerts(@PathVariable Long studentId, @AuthenticationPrincipal UserDetails principal) {
        requireParentPortalFeature();
        User parent = requireRole(principal, User.Role.PARENT);
        return claimService.parentAlerts(parent.getId(), parent.getTenantId(), studentId);
    }

    private User requireRole(UserDetails principal, User.Role role) {
        if (principal == null) throw new AccessDeniedException("Portal access denied");
        return requireRole(userRepository.findByUsername(principal.getUsername()).orElse(null), role);
    }

    private User requireRole(User user, User.Role role) {
        Long tenantId = TenantContext.getCurrentTenantId();
        if (user == null || user.getRole() != role || tenantId == null
                || !tenantId.equals(user.getTenantId())) {
            throw new AccessDeniedException("Portal access denied");
        }
        return user;
    }
}
