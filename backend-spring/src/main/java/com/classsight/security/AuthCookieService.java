package com.classsight.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class AuthCookieService {

    public static final String ACCESS_COOKIE_NAME = "cs_access";
    public static final String REFRESH_COOKIE_NAME = "cs_refresh";
    public static final String LEGACY_JWT_COOKIE_NAME = "jwt";

    private final Environment environment;
    private final boolean cookieSecureFlag;
    private final Duration accessTokenTtl;
    private final Duration refreshTokenTtl;

    public AuthCookieService(
            Environment environment,
            @Value("${auth.cookie.secure:false}") boolean cookieSecureFlag,
            @Value("${auth.access-token-ttl:15m}") Duration accessTokenTtl,
            @Value("${auth.refresh-token-ttl:14d}") Duration refreshTokenTtl) {
        this.environment = environment;
        this.cookieSecureFlag = cookieSecureFlag;
        this.accessTokenTtl = accessTokenTtl;
        this.refreshTokenTtl = refreshTokenTtl;
    }

    public boolean isSecureCookie() {
        return cookieSecureFlag || (environment != null && environment.acceptsProfiles(Profiles.of("prod")));
    }

    public void addAccessCookie(HttpServletResponse response, String jwt) {
        ResponseCookie cookie = ResponseCookie.from(ACCESS_COOKIE_NAME, jwt)
                .httpOnly(true)
                .secure(isSecureCookie())
                .path("/")
                .sameSite("Lax")
                .maxAge(accessTokenTtl)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    public void addRefreshCookie(HttpServletResponse response, String rawRefreshToken) {
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE_NAME, rawRefreshToken)
                .httpOnly(true)
                .secure(isSecureCookie())
                .path("/auth")
                .sameSite("Strict")
                .maxAge(refreshTokenTtl)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    public void clearAuthCookies(HttpServletResponse response) {
        boolean secure = isSecureCookie();
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(ACCESS_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(secure)
                .path("/")
                .sameSite("Lax")
                .maxAge(0)
                .build().toString());
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(REFRESH_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(secure)
                .path("/auth")
                .sameSite("Strict")
                .maxAge(0)
                .build().toString());
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(LEGACY_JWT_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(secure)
                .path("/")
                .maxAge(0)
                .build().toString());
    }

    public String extractRefreshCookie(HttpServletRequest request) {
        if (request == null || request.getCookies() == null) {
            return null;
        }
        for (Cookie cookie : request.getCookies()) {
            if (REFRESH_COOKIE_NAME.equals(cookie.getName())) {
                String value = cookie.getValue();
                return (value == null || value.isBlank()) ? null : value;
            }
        }
        return null;
    }
}
