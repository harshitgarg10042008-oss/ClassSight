package com.classsight.controller;

import com.classsight.entity.User;
import com.classsight.repository.UserRepository;
import com.classsight.security.ClientIpResolver;
import com.classsight.service.OwnerTrashService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Platform-owner delete powers + supporting lists, under /api/owner/**.
 * SecurityConfig requires ROLE_PLATFORM_OWNER on every path here.
 * Every mutation re-authenticates (password or TOTP), previews row counts,
 * requires the exact typed name, soft-deletes for 7 days, then purges.
 */
@RestController
@RequestMapping("/api/owner")
public class OwnerTrashController {

    public record ReauthBody(String password, String code) {}
    public record PreviewBody(@NotBlank String entityType, Long entityId, List<Long> entityIds) {}
    public record DeleteBody(@NotBlank String entityType, Long entityId, List<Long> entityIds,
                             String confirmName, String password, String code) {}

    private final OwnerTrashService trash;
    private final UserRepository userRepository;
    private final ClientIpResolver clientIpResolver;

    public OwnerTrashController(OwnerTrashService trash, UserRepository userRepository,
                                ClientIpResolver clientIpResolver) {
        this.trash = trash;
        this.userRepository = userRepository;
        this.clientIpResolver = clientIpResolver;
    }

    @GetMapping("/trash")
    public ResponseEntity<Map<String, Object>> trash(@RequestParam(required = false) String status) {
        return ResponseEntity.ok(trash.list(status));
    }

    @PostMapping("/trash/preview")
    public ResponseEntity<Map<String, Object>> preview(
            @Valid @RequestBody PreviewBody body) {
        return ResponseEntity.ok(trash.preview(body.entityType(), body.entityId(), body.entityIds()));
    }

    @PostMapping("/trash")
    public ResponseEntity<Map<String, Object>> softDelete(
            @Valid @RequestBody DeleteBody body,
            Authentication authentication,
            HttpServletRequest request) {
        User owner = requireOwner(authentication);
        return ResponseEntity.ok(trash.softDelete(owner, body.entityType(), body.entityId(),
                body.entityIds(), body.confirmName(), body.password(), body.code(),
                clientIpResolver.resolve(request), request.getHeader("User-Agent")));
    }

    @PostMapping("/trash/group/{groupKey}/undo")
    public ResponseEntity<Map<String, Object>> undoGroup(
            @PathVariable String groupKey,
            Authentication authentication,
            HttpServletRequest request) {
        User owner = requireOwner(authentication);
        return ResponseEntity.ok(trash.undoGroup(owner, groupKey, clientIpResolver.resolve(request)));
    }

    @PostMapping("/trash/{id}/undo")
    public ResponseEntity<Map<String, Object>> undo(
            @PathVariable long id,
            Authentication authentication,
            HttpServletRequest request) {
        User owner = requireOwner(authentication);
        return ResponseEntity.ok(trash.undo(owner, id, clientIpResolver.resolve(request)));
    }

    @PostMapping("/trash/{id}/purge")
    public ResponseEntity<Map<String, Object>> purgeNow(
            @PathVariable long id,
            @RequestBody(required = false) ReauthBody body,
            Authentication authentication,
            HttpServletRequest request) {
        User owner = requireOwner(authentication);
        String password = body == null ? null : body.password();
        String code = body == null ? null : body.code();
        return ResponseEntity.ok(trash.purgeNow(owner, id, password, code,
                clientIpResolver.resolve(request), request.getHeader("User-Agent")));
    }

    @GetMapping("/users")
    public ResponseEntity<Map<String, Object>> users(
            @RequestParam(required = false) Long tenantId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(trash.users(tenantId, q, Math.max(0, page),
                Math.min(Math.max(1, size), 100)));
    }

    @GetMapping("/students")
    public ResponseEntity<Map<String, Object>> students(
            @RequestParam(required = false) Long tenantId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(trash.students(tenantId, q, Math.max(0, page),
                Math.min(Math.max(1, size), 100)));
    }

    /** Roster + attendance CSV export (ZIP) — offered before an institution purge. */
    @GetMapping("/institutions/{id}/export")
    public ResponseEntity<byte[]> exportInstitution(@PathVariable long id) {
        byte[] zip = trash.exportInstitution(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"institution-" + id + "-export.zip\"")
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(zip);
    }

    private User requireOwner(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof UserDetails details)) {
            throw new AccessDeniedException("Authentication required");
        }
        User user = userRepository.findByUsername(details.getUsername())
                .orElseGet(() -> userRepository.findByEmail(details.getUsername())
                        .orElseThrow(() -> new AccessDeniedException("User not found")));
        if (user.getRole() != User.Role.PLATFORM_OWNER) {
            throw new AccessDeniedException("Platform owner role required");
        }
        return user;
    }
}
