package com.classsight.controller;

import com.classsight.dto.LoginRequest;
import com.classsight.dto.LoginResponse;
import com.classsight.dto.UserResponse;
import com.classsight.entity.AuthEvent;
import com.classsight.entity.RefreshToken;
import com.classsight.entity.Tenant;
import com.classsight.entity.User;
import com.classsight.repository.TenantRepository;
import com.classsight.repository.UserRepository;
import com.classsight.security.AuthCookieService;
import com.classsight.security.ClientIpResolver;
import com.classsight.security.JwtUtil;
import com.classsight.service.AuthEventService;
import com.classsight.service.RefreshTokenService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/auth")
public class AuthController {

    @Autowired
    private AuthenticationManager authenticationManager;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private AuthCookieService authCookieService;

    @Autowired
    private RefreshTokenService refreshTokenService;

    @Autowired
    private AuthEventService authEventService;

    @Autowired
    private ClientIpResolver clientIpResolver;

    @PostMapping("/login")
    public ResponseEntity<?> login(
            @Valid @RequestBody LoginRequest loginRequest,
            HttpServletRequest request,
            HttpServletResponse response) {
        String ip = clientIpResolver.resolve(request);
        String userAgent = request.getHeader("User-Agent");
        try {
            Authentication authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(
                            loginRequest.getUsernameOrEmail(),
                            loginRequest.getPassword()
                    )
            );

            UserDetails userDetails = (UserDetails) authentication.getPrincipal();

            User user = userRepository.findByUsername(userDetails.getUsername())
                    .orElseGet(() -> userRepository.findByEmail(userDetails.getUsername())
                            .orElseThrow(() -> new RuntimeException("User not found")));

            if (user.getTenantId() != null) {
                Tenant tenant = tenantRepository.findById(user.getTenantId()).orElse(null);
                if (tenant == null || tenant.getStatus() != Tenant.TenantStatus.ACTIVE) {
                    return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Invalid username or password");
                }
            }

            String accessToken = jwtUtil.generateToken(user);
            RefreshTokenService.IssuedToken issuedRefresh = refreshTokenService.issueNewFamily(user, ip, userAgent);

            authCookieService.addAccessCookie(response, accessToken);
            authCookieService.addRefreshCookie(response, issuedRefresh.rawToken());
            authEventService.record(user.getTenantId(), user.getId(), user.getUsername(),
                    AuthEvent.EventType.LOGIN_OK, ip, userAgent);

            return ResponseEntity.ok(new LoginResponse(
                    accessToken,
                    user.getId(),
                    user.getUsername(),
                    user.getFullName(),
                    user.getEmail(),
                    user.getRole().name()
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Invalid username or password");
        }
    }

    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(HttpServletRequest request, HttpServletResponse response) {
        String rawRefresh = authCookieService.extractRefreshCookie(request);
        String ip = clientIpResolver.resolve(request);
        String userAgent = request.getHeader("User-Agent");

        RefreshTokenService.RotationResult result = refreshTokenService.rotate(rawRefresh, ip, userAgent);
        if (result instanceof RefreshTokenService.RotationResult.Rotated rotated) {
            User user = rotated.user();
            String accessToken = jwtUtil.generateToken(user);
            authCookieService.addAccessCookie(response, accessToken);
            authCookieService.addRefreshCookie(response, rotated.rawToken());
            return ResponseEntity.ok(new LoginResponse(
                    accessToken,
                    user.getId(),
                    user.getUsername(),
                    user.getFullName(),
                    user.getEmail(),
                    user.getRole().name()
            ));
        }
        if (result instanceof RefreshTokenService.RotationResult.RaceConflict) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("code", "REFRESH_RACE", "message", "Refresh already in progress"));
        }

        authCookieService.clearAuthCookies(response);
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("code", "REFRESH_INVALID", "message", "Session expired. Please log in again."));
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logoutPost(
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {
        return performLogout(authentication, request, response);
    }

    @GetMapping("/logout")
    public ResponseEntity<?> logoutGet(
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {
        return performLogout(authentication, request, response);
    }

    @PostMapping("/logout-all")
    public ResponseEntity<?> logoutAll(
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {
        if (authentication == null || !(authentication.getPrincipal() instanceof UserDetails userDetails)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Unauthorized"));
        }
        User user = findUser(userDetails.getUsername());
        String ip = clientIpResolver.resolve(request);
        String userAgent = request.getHeader("User-Agent");
        refreshTokenService.revokeAllForUser(user, ip, userAgent);
        authCookieService.clearAuthCookies(response);
        return ResponseEntity.ok(Map.of("status", "logged_out_all"));
    }

    @GetMapping("/me")
    public ResponseEntity<?> getCurrentUser(Authentication authentication) {
        UserDetails userDetails = (UserDetails) authentication.getPrincipal();
        User user = findUser(userDetails.getUsername());

        Tenant tenant = user.getTenantId() == null ? null
                : tenantRepository.findById(user.getTenantId()).orElse(null);

        return ResponseEntity.ok(new UserResponse(user, tenant));
    }

    private ResponseEntity<?> performLogout(
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {
        String rawRefresh = authCookieService.extractRefreshCookie(request);
        String ip = clientIpResolver.resolve(request);
        String userAgent = request.getHeader("User-Agent");

        Optional<RefreshToken> revoked = refreshTokenService.revokeFamilyByRawToken(rawRefresh, "LOGOUT");
        if (revoked.isPresent()) {
            RefreshToken token = revoked.get();
            String username = userRepository.findById(token.getUserId()).map(User::getUsername).orElse(null);
            authEventService.record(token.getTenantId(), token.getUserId(), username,
                    AuthEvent.EventType.LOGOUT, ip, userAgent);
        } else if (authentication != null && authentication.getPrincipal() instanceof UserDetails userDetails) {
            userRepository.findByUsername(userDetails.getUsername()).ifPresent(user ->
                    authEventService.record(user.getTenantId(), user.getId(), user.getUsername(),
                            AuthEvent.EventType.LOGOUT, ip, userAgent));
        }

        authCookieService.clearAuthCookies(response);
        return ResponseEntity.ok("Logged out");
    }

    private User findUser(String usernameOrEmail) {
        return userRepository.findByUsername(usernameOrEmail)
                .orElseGet(() -> userRepository.findByEmail(usernameOrEmail)
                        .orElseThrow(() -> new RuntimeException("User not found")));
    }
}
