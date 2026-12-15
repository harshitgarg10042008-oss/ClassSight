package com.classsight.security;

import com.classsight.entity.User;
import com.classsight.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private UserDetailsServiceImpl userDetailsService;

    @Autowired(required = false)
    private UserRepository userRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        final String requestTokenHeader = request.getHeader("Authorization");

        String username = null;
        String jwtToken = null;

        if (requestTokenHeader != null && requestTokenHeader.startsWith("Bearer ")) {
            jwtToken = requestTokenHeader.substring(7);
            try {
                username = jwtUtil.getUsernameFromToken(jwtToken);
            } catch (IllegalArgumentException e) {
                logger.debug("Unable to parse Bearer JWT");
                jwtToken = null;
            } catch (Exception e) {
                logger.debug("Bearer JWT expired or invalid");
                jwtToken = null;
            }
        }

        // Fallback: read JWT from HttpOnly cs_access cookie (old `jwt` cookie is intentionally ignored)
        if (jwtToken == null && request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) {
                if (AuthCookieService.ACCESS_COOKIE_NAME.equals(cookie.getName())) {
                    jwtToken = cookie.getValue();
                    try {
                        username = jwtUtil.getUsernameFromToken(jwtToken);
                    } catch (Exception e) {
                        logger.debug("Invalid or expired cs_access cookie");
                        jwtToken = null;
                    }
                    break;
                }
            }
        }

        try {
            if (username != null && jwtToken != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                UserDetails userDetails;
                try {
                    userDetails = userDetailsService.loadUserByUsername(username);
                } catch (RuntimeException e) {
                    // Deleted/disabled principal: treat as unauthenticated, never 500.
                    userDetails = null;
                }
                if (userDetails == null) {
                    filterChain.doFilter(request, response);
                    return;
                }

                if (userDetails.isEnabled() && jwtUtil.validateToken(jwtToken, userDetails)) {
                    UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                            userDetails, null, userDetails.getAuthorities());
                    authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authentication);

                    Long tenantId = jwtUtil.getTenantIdFromToken(jwtToken);
                    String role = jwtUtil.getRoleFromToken(jwtToken);
                    if (role == null && userRepository != null) {
                        User user = userRepository.findByUsername(username).orElse(null);
                        if (user != null) {
                            tenantId = user.getTenantId();
                            role = user.getRole() != null ? user.getRole().name() : null;
                        }
                    }
                    TenantContext.set(tenantId, role);
                }
            }

            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }
}
