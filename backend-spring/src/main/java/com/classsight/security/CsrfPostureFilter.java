package com.classsight.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * Rejects cross-site "simple" state-changing requests (application/x-www-form-urlencoded,
 * multipart/form-data, text/plain, or empty Content-Type without CORS preflight) unless
 * authenticated via an explicit Bearer header, carrying a custom header (X-Requested-With),
 * sending JSON, or presenting a double-submit X-XSRF-TOKEN matching the XSRF-TOKEN cookie.
 */
@Component
public class CsrfPostureFilter extends OncePerRequestFilter {

    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String method = request.getMethod();
        if (method == null || SAFE_METHODS.contains(method.toUpperCase())) {
            filterChain.doFilter(request, response);
            return;
        }

        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        if (isJsonContentType(request.getContentType())
                || hasNonBlankHeader(request, "X-Requested-With")
                || hasValidDoubleSubmitCsrf(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(
                "{\"status\":\"error\",\"code\":\"CSRF_REJECTED\","
                + "\"message\":\"CSRF protection: JSON Content-Type, X-Requested-With, or valid X-XSRF-TOKEN header required\"}");
    }

    private static boolean isJsonContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return false;
        }
        try {
            MediaType mediaType = MediaType.parseMediaType(contentType);
            return MediaType.APPLICATION_JSON.isCompatibleWith(mediaType)
                    || mediaType.getSubtype().endsWith("+json");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean hasNonBlankHeader(HttpServletRequest request, String name) {
        String value = request.getHeader(name);
        return value != null && !value.isBlank();
    }

    private static boolean hasValidDoubleSubmitCsrf(HttpServletRequest request) {
        String headerToken = request.getHeader("X-XSRF-TOKEN");
        if (headerToken == null || headerToken.isBlank() || request.getCookies() == null) {
            return false;
        }
        for (Cookie cookie : request.getCookies()) {
            if ("XSRF-TOKEN".equals(cookie.getName()) && headerToken.equals(cookie.getValue())) {
                return true;
            }
        }
        return false;
    }
}
