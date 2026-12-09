package com.classsight.controller;

import com.classsight.entity.AuthEvent;
import com.classsight.entity.User;
import com.classsight.exception.ResourceNotFoundException;
import com.classsight.repository.AuthEventRepository;
import com.classsight.repository.UserRepository;
import com.classsight.security.ClientIpResolver;
import com.classsight.security.TenantContext;
import com.classsight.security.TenantGuard;
import com.classsight.service.AuthEventService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/admin")
public class AdminUserController {

    public record AuthEventDto(
            Long id,
            Long userId,
            String usernameAttempted,
            String type,
            String ip,
            String userAgent,
            LocalDateTime createdAt
    ) {
        static AuthEventDto from(AuthEvent e) {
            return new AuthEventDto(
                    e.getId(),
                    e.getUserId(),
                    e.getUsernameAttempted(),
                    e.getType().name(),
                    e.getIp(),
                    e.getUserAgent(),
                    e.getCreatedAt()
            );
        }
    }

    private final UserRepository userRepository;
    private final AuthEventRepository authEventRepository;
    private final AuthEventService authEventService;
    private final ClientIpResolver clientIpResolver;

    public AdminUserController(
            UserRepository userRepository,
            AuthEventRepository authEventRepository,
            AuthEventService authEventService,
            ClientIpResolver clientIpResolver) {
        this.userRepository = userRepository;
        this.authEventRepository = authEventRepository;
        this.authEventService = authEventService;
        this.clientIpResolver = clientIpResolver;
    }

    @PostMapping("/users/{id}/unlock")
    public ResponseEntity<Map<String, Object>> unlockUser(
            @PathVariable Long id,
            HttpServletRequest request) {
        User target = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        TenantGuard.requireSameTenant(target.getTenantId(), "User");

        target.setFailedLoginCount(0);
        target.setLastFailedLoginAt(null);
        target.setLockedUntil(null);
        userRepository.save(target);

        authEventService.record(
                target.getTenantId(),
                target.getId(),
                target.getUsername(),
                AuthEvent.EventType.UNLOCKED,
                clientIpResolver.resolve(request),
                request.getHeader("User-Agent")
        );

        return ResponseEntity.ok(Map.of(
                "status", "unlocked",
                "userId", target.getId(),
                "username", target.getUsername()
        ));
    }

    @GetMapping("/auth-events")
    public List<AuthEventDto> getTenantAuthEvents() {
        Long tenantId = TenantContext.requireTenantId();
        return authEventRepository.findTop100ByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(AuthEventDto::from)
                .toList();
    }
}
