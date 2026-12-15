package com.classsight.controller;

import com.classsight.entity.User;
import com.classsight.repository.UserRepository;
import com.classsight.security.ClientIpResolver;
import com.classsight.service.OwnerLogsService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Platform-owner log inspection, CSV export, clear logs, and retention settings under /api/owner/logs/**. */
@RestController
@RequestMapping("/api/owner/logs")
public class OwnerLogsController {

    public record ClearPreviewBody(@NotBlank String logType, @NotBlank String cutoffMode, LocalDate cutoffDate) {}
    public record ClearBody(@NotBlank String logType, @NotBlank String cutoffMode, LocalDate cutoffDate,
                            String confirmText, String password, String code) {}
    public record RetentionBody(@NotBlank String logType, Integer retentionDays) {}

    private final OwnerLogsService logs;
    private final UserRepository users;
    private final ClientIpResolver clientIpResolver;

    public OwnerLogsController(OwnerLogsService logs, UserRepository users, ClientIpResolver clientIpResolver) {
        this.logs = logs;
        this.users = users;
        this.clientIpResolver = clientIpResolver;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> list(
            @RequestParam(defaultValue = "AUDIT_LOG") String type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) Long tenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok(logs.list(type, from, to, actor, action, tenantId,
                Math.max(0, page), Math.min(Math.max(1, size), 100)));
    }

    @GetMapping("/export.csv")
    public ResponseEntity<byte[]> exportCsv(
            @RequestParam(defaultValue = "AUDIT_LOG") String type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) Long tenantId,
            @RequestParam(required = false) String cutoffMode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate cutoffDate) {
        byte[] csv = logs.exportCsv(type, from, to, actor, action, tenantId, cutoffMode, cutoffDate)
                .getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"owner-logs-" + type.toLowerCase() + ".csv\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=utf-8"))
                .body(csv);
    }

    @PostMapping("/clear/preview")
    public ResponseEntity<Map<String, Object>> preview(@Valid @RequestBody ClearPreviewBody body) {
        return ResponseEntity.ok(logs.previewClear(body.logType(), body.cutoffMode(), body.cutoffDate()));
    }

    @PostMapping("/clear")
    public ResponseEntity<Map<String, Object>> clear(
            @Valid @RequestBody ClearBody body,
            Authentication authentication,
            HttpServletRequest request) {
        User owner = requireOwner(authentication);
        return ResponseEntity.ok(logs.clearLogs(owner, body.logType(), body.cutoffMode(), body.cutoffDate(),
                body.confirmText(), body.password(), body.code(),
                clientIpResolver.resolve(request), request.getHeader("User-Agent")));
    }

    @GetMapping("/retention")
    public ResponseEntity<List<Map<String, Object>>> retention() {
        return ResponseEntity.ok(logs.listRetention());
    }

    @PutMapping("/retention")
    public ResponseEntity<Map<String, Object>> updateRetention(
            @Valid @RequestBody RetentionBody body,
            Authentication authentication,
            HttpServletRequest request) {
        User owner = requireOwner(authentication);
        return ResponseEntity.ok(logs.updateRetention(owner, body.logType(), body.retentionDays(),
                clientIpResolver.resolve(request)));
    }

    /** Executes the exact scheduled retention sweep on demand (PLATFORM_OWNER-only). */
    @PostMapping("/retention/run")
    public ResponseEntity<Map<String, Integer>> runRetentionNow(Authentication authentication) {
        requireOwner(authentication);
        return ResponseEntity.ok(logs.runRetentionSweep());
    }

    private User requireOwner(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof UserDetails details)) {
            throw new AccessDeniedException("Authentication required");
        }
        User user = users.findByUsername(details.getUsername())
                .orElseGet(() -> users.findByEmail(details.getUsername())
                        .orElseThrow(() -> new AccessDeniedException("User not found")));
        if (user.getRole() != User.Role.PLATFORM_OWNER) {
            throw new AccessDeniedException("Platform owner role required");
        }
        return user;
    }
}
