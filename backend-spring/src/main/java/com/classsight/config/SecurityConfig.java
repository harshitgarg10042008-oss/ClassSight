package com.classsight.config;

import com.classsight.security.CsrfPostureFilter;
import com.classsight.security.JwtAuthenticationFilter;
import com.classsight.security.PasswordUpgradeService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Autowired
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @Autowired
    private CsrfPostureFilter csrfPostureFilter;

    @Autowired
    private com.classsight.security.ApiSecurityHeadersFilter apiSecurityHeadersFilter;

    @Value("${app.cors.allowed-origins:http://localhost:*,http://127.0.0.1:*}")
    private String allowedOrigins;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(csrf -> csrf
                .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                .ignoringRequestMatchers("/auth/**",
                    "/api/**", "/capture", "/capture/**",
                    "/students/**", "/student/**", "/admin/**", "/teacher/**",
                    "/api/v1/external/**", "/public/plans/**")
                .ignoringRequestMatchers(SecurityConfig::isBearerOwnerRequest, SecurityConfig::isBearerPortalRequest))
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint(authenticationEntryPoint())
                .accessDeniedHandler(accessDeniedHandler()))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers("/health", "/actuator/**", "/error", "/csrf", "/auth/login", "/auth/refresh", "/auth/logout", "/auth/2fa/verify", "/login", "/*.html", "/css/**", "/js/**", "/images/**", "/public/plans", "/public/plans/**").permitAll()
                // B1c public self-service auth endpoints (enumeration-safe, rate-limited in controllers)
                .requestMatchers("/auth/signup", "/auth/verify-email", "/auth/resend-verification",
                        "/auth/forgot-password", "/auth/reset-password", "/auth/accept-invite",
                        "/auth/invite-info", "/auth/institutions/lookup", "/auth/join-request",
                        "/auth/password-change/complete", "/auth/2fa/setup", "/auth/2fa/setup-confirm").permitAll()
                .requestMatchers("/auth/me", "/auth/change-password", "/auth/logout-all", "/auth/2fa/**").authenticated()
                .requestMatchers("/owner/**", "/api/owner/**").hasRole("PLATFORM_OWNER")
                .requestMatchers("/api/v1/external/**").permitAll()
                .requestMatchers("/admin/users/*/unlock", "/admin/auth-events", "/admin/audit-log", "/admin/plan", "/admin/security/2fa-requirement", "/admin/notification-preferences").hasRole("INSTITUTION_ADMIN")
                .requestMatchers("/admin/portal-claims/**", "/admin/guardian-links/**",
                        "/admin/webhooks/**", "/admin/api-keys/**").hasRole("INSTITUTION_ADMIN")
                .requestMatchers("/admin/**").hasAnyRole("INSTITUTION_ADMIN", "HOD")
                .requestMatchers("/teacher/**").hasAnyRole("INSTITUTION_ADMIN", "HOD", "TEACHER")
                .requestMatchers("/student/**").hasAnyRole("INSTITUTION_ADMIN", "HOD", "TEACHER", "STUDENT")
                .requestMatchers("/students/**", "/capture/**", "/capture").hasAnyRole("INSTITUTION_ADMIN", "HOD", "TEACHER")
                .requestMatchers("/api/attendance-sessions/**").hasAnyRole("INSTITUTION_ADMIN", "HOD", "TEACHER")
                .requestMatchers("/api/analytics/**").hasAnyRole("INSTITUTION_ADMIN", "HOD", "TEACHER")
                .requestMatchers("/api/disputes/**").hasAnyRole("INSTITUTION_ADMIN", "HOD", "TEACHER")
                .requestMatchers("/api/student-leaves/**").hasAnyRole("INSTITUTION_ADMIN", "HOD", "TEACHER")
                .requestMatchers("/api/students/*/biometrics").hasAnyRole("INSTITUTION_ADMIN", "HOD")
                .requestMatchers("/api/timetable/current-period", "/api/timetable/today").hasAnyRole("INSTITUTION_ADMIN", "HOD", "TEACHER")
                .requestMatchers("/api/timetable/**").hasAnyRole("INSTITUTION_ADMIN", "HOD")
                // Razorpay webhook: no session — authenticity is the HMAC signature.
                .requestMatchers("/api/billing/webhook").permitAll()
                // Role hardening: faculty/admin-only APIs (students, portals and /api/v1/external
                // keep their own dedicated rules above).
                .requestMatchers("/api/billing/**").hasAnyRole("INSTITUTION_ADMIN", "HOD")
                .requestMatchers("/api/students/import/**", "/api/rooms", "/api/cameras", "/api/class-sections",
                        "/api/capture-warnings/**", "/api/institution/**", "/api/classes/**",
                        "/api/on-duty/**", "/api/attendance-records/**")
                    .hasAnyRole("INSTITUTION_ADMIN", "HOD", "TEACHER")
                .anyRequest().authenticated()
            )
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(csrfPostureFilter, JwtAuthenticationFilter.class)
            .addFilterAfter(apiSecurityHeadersFilter, CsrfPostureFilter.class);
        return http.build();
    }

    private static boolean isBearerOwnerRequest(HttpServletRequest request) {
        String contextPath = request.getContextPath();
        String path = request.getRequestURI().substring(contextPath == null ? 0 : contextPath.length());
        String authorization = request.getHeader("Authorization");
        return path.startsWith("/owner/") && authorization != null && authorization.startsWith("Bearer ");
    }

    private static boolean isBearerPortalRequest(HttpServletRequest request) {
        String contextPath = request.getContextPath();
        String path = request.getRequestURI().substring(contextPath == null ? 0 : contextPath.length());
        String authorization = request.getHeader("Authorization");
        return path.startsWith("/portal/") && authorization != null && authorization.startsWith("Bearer ");
    }

    @Bean
    public org.springframework.security.web.access.AccessDeniedHandler accessDeniedHandler() {
        return (HttpServletRequest request, HttpServletResponse response, org.springframework.security.access.AccessDeniedException accessDeniedException) -> {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"status\":\"error\",\"message\":\"Forbidden\"}");
        };
    }

    @Bean
    public AuthenticationEntryPoint authenticationEntryPoint() {
        return (HttpServletRequest request, HttpServletResponse response, org.springframework.security.core.AuthenticationException authException) -> {
            if (isLegacyHtmlPageRequest(request)) {
                response.sendRedirect("/login");
                return;
            }
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"status\":\"error\",\"message\":\"Unauthorized\"}");
        };
    }

    private boolean isLegacyHtmlPageRequest(HttpServletRequest request) {
        if (!"GET".equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        String accept = request.getHeader("Accept");
        if (accept == null || !accept.contains("text/html")) {
            return false;
        }
        String path = request.getRequestURI();
        return "/select-room".equals(path)
                || "/select-subject".equals(path)
                || "/capture".equals(path)
                || "/analytics".equals(path)
                || path.startsWith("/review/");
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> patterns = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        configuration.setAllowedOriginPatterns(patterns.isEmpty() ? List.of("http://localhost:*", "http://127.0.0.1:*") : patterns);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setExposedHeaders(List.of("X-XSRF-TOKEN", "Authorization"));
        configuration.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder(PasswordUpgradeService passwordUpgradeService) {
        return passwordUpgradeService.getVerifyingEncoder();
    }

    @Bean
    public org.springframework.web.client.RestTemplate restTemplate() {
        return new org.springframework.web.client.RestTemplate();
    }
}
