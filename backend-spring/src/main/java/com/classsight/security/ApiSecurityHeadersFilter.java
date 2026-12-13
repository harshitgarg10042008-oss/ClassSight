package com.classsight.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * Strict security headers for JSON API surface only. Legacy Thymeleaf pages
 * (/login.html, /css, /js, /images) keep Spring's default headers so their
 * stylesheets and scripts keep working.
 */
@Component
public class ApiSecurityHeadersFilter extends OncePerRequestFilter {

    private static final Set<String> API_PREFIXES = Set.of(
            "/api/", "/auth/", "/owner/", "/admin/", "/teacher/", "/student/",
            "/students/", "/capture", "/portal/", "/public/", "/billing/",
            "/csrf", "/health", "/actuator/"
    );

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String path = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && path.startsWith(contextPath)) {
            path = path.substring(contextPath.length());
        }
        if (API_PREFIXES.stream().anyMatch(path::startsWith)) {
            response.setHeader("Content-Security-Policy",
                    "default-src 'none'; frame-ancestors 'none'; base-uri 'none'");
            response.setHeader("X-Frame-Options", "DENY");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader("Referrer-Policy", "no-referrer");
            response.setHeader("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
            response.setHeader("Strict-Transport-Security", "max-age=31536000; includeSubDomains");
        }
        chain.doFilter(request, response);
    }
}
