package com.classsight.security;

import com.classsight.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

@Component
public class JwtUtil {

    @Value("${jwt.secret}")
    private String secret;

    @Value("${auth.access-token-ttl:15m}")
    private Duration accessTokenTtl = Duration.ofMinutes(15);

    private Clock clock = Clock.systemUTC();

    public JwtUtil() {}

    @Autowired
    public void setClock(Clock clock) {
        if (clock != null) {
            this.clock = clock;
        }
    }

    public void setAccessTokenTtl(Duration accessTokenTtl) {
        if (accessTokenTtl != null) {
            this.accessTokenTtl = accessTokenTtl;
        }
    }

    public Duration getAccessTokenTtl() {
        return accessTokenTtl;
    }

    private SecretKey getSigningKey() {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public String getUsernameFromToken(String token) {
        return getClaimFromToken(token, Claims::getSubject);
    }

    public String getJtiFromToken(String token) {
        return getClaimFromToken(token, Claims::getId);
    }

    public Date getExpirationDateFromToken(String token) {
        return getClaimFromToken(token, Claims::getExpiration);
    }

    public <T> T getClaimFromToken(String token, Function<Claims, T> claimsResolver) {
        final Claims claims = getAllClaimsFromToken(token);
        return claimsResolver.apply(claims);
    }

    private Claims getAllClaimsFromToken(String token) {
        return Jwts.parser()
                .clock(() -> Date.from(clock.instant()))
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private Boolean isTokenExpired(String token) {
        final Date expiration = getExpirationDateFromToken(token);
        return !expiration.toInstant().isAfter(clock.instant());
    }

    public String generateToken(UserDetails userDetails) {
        Map<String, Object> claims = new HashMap<>();
        return doGenerateToken(claims, userDetails.getUsername());
    }

    public String generateToken(User user) {
        Map<String, Object> claims = new HashMap<>();
        if (user.getTenantId() != null) {
            claims.put("tenant_id", user.getTenantId());
        }
        if (user.getRole() != null) {
            claims.put("role", user.getRole().name());
        }
        return doGenerateToken(claims, user.getUsername());
    }

    public Long getTenantIdFromToken(String token) {
        Object val = getClaimFromToken(token, claims -> claims.get("tenant_id"));
        if (val instanceof Number number) {
            return number.longValue();
        }
        return null;
    }

    public String getRoleFromToken(String token) {
        return getClaimFromToken(token, claims -> claims.get("role", String.class));
    }

    /** Short-lived pre-auth challenge token (e.g. forced password change). */
    public String generateChallengeToken(User user, String purpose, Duration ttl) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("purpose", purpose);
        claims.put("uid", user.getId());
        if (user.getTenantId() != null) {
            claims.put("tenant_id", user.getTenantId());
        }
        Instant now = clock.instant();
        return Jwts.builder()
                .claims(claims)
                .id(UUID.randomUUID().toString())
                .subject(user.getUsername())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ttl)))
                .signWith(getSigningKey())
                .compact();
    }

    /** Returns the parsed claims, or null when the token is missing/invalid/expired. */
    public Claims parseClaimsSafe(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        try {
            return getAllClaimsFromToken(token);
        } catch (Exception e) {
            return null;
        }
    }

    private String doGenerateToken(Map<String, Object> claims, String subject) {
        Instant now = clock.instant();
        Instant exp = now.plus(accessTokenTtl);
        return Jwts.builder()
                .claims(claims)
                .id(UUID.randomUUID().toString())
                .subject(subject)
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(getSigningKey())
                .compact();
    }

    public Boolean validateToken(String token, UserDetails userDetails) {
        final String username = getUsernameFromToken(token);
        return (username.equals(userDetails.getUsername()) && !isTokenExpired(token));
    }
}
