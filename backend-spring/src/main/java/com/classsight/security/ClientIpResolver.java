package com.classsight.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

@Component
public class ClientIpResolver {

    private final List<IpAddressMatcher> trustedProxyMatchers;

    public ClientIpResolver(@Value("${auth.trusted-proxies:}") String trustedProxies) {
        if (trustedProxies == null || trustedProxies.isBlank()) {
            this.trustedProxyMatchers = List.of();
        } else {
            this.trustedProxyMatchers = Arrays.stream(trustedProxies.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(IpAddressMatcher::new)
                    .toList();
        }
    }

    public String resolve(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String remoteAddr = request.getRemoteAddr();
        if (remoteAddr == null || remoteAddr.isBlank()) {
            remoteAddr = "unknown";
        }
        if (trustedProxyMatchers.isEmpty() || !isTrustedProxy(remoteAddr)) {
            return truncate(remoteAddr, 64);
        }
        String xff = request.getHeader("X-Forwarded-For");
        if (xff == null || xff.isBlank()) {
            return truncate(remoteAddr, 64);
        }
        String[] parts = xff.split(",");
        for (int i = parts.length - 1; i >= 0; i--) {
            String candidate = parts[i].trim();
            if (!candidate.isEmpty() && !isTrustedProxy(candidate)) {
                return truncate(candidate, 64);
            }
        }
        String first = parts[0].trim();
        return truncate(first.isEmpty() ? remoteAddr : first, 64);
    }

    private boolean isTrustedProxy(String ip) {
        for (IpAddressMatcher matcher : trustedProxyMatchers) {
            try {
                if (matcher.matches(ip)) {
                    return true;
                }
            } catch (IllegalArgumentException ignored) {
                // Ignore malformed proxy/IP comparisons
            }
        }
        return false;
    }

    private static String truncate(String val, int maxLen) {
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }
}
