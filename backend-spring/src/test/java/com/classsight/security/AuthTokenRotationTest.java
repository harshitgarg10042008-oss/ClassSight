package com.classsight.security;

import com.classsight.controller.AuthController;
import com.classsight.entity.AuthEvent;
import com.classsight.entity.RefreshToken;
import com.classsight.entity.Tenant;
import com.classsight.entity.User;
import com.classsight.repository.RefreshTokenRepository;
import com.classsight.repository.TenantRepository;
import com.classsight.repository.UserRepository;
import com.classsight.service.AuthEventService;
import com.classsight.service.RefreshTokenService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuthTokenRotationTest {

    private static class MutableClock extends Clock {
        private final AtomicReference<Instant> instant;

        MutableClock(Instant initial) {
            this.instant = new AtomicReference<>(initial);
        }

        void advance(Duration d) {
            instant.updateAndGet(cur -> cur.plus(d));
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant.get();
        }
    }

    private MutableClock clock;
    private RefreshTokenRepository refreshTokenRepository;
    private UserRepository userRepository;
    private TenantRepository tenantRepository;
    private AuthEventService authEventService;
    private RefreshTokenService refreshTokenService;
    private JwtUtil jwtUtil;
    private User teacher;
    private Tenant activeTenant;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-09T10:00:00Z"));
        refreshTokenRepository = mock(RefreshTokenRepository.class);
        userRepository = mock(UserRepository.class);
        tenantRepository = mock(TenantRepository.class);
        authEventService = mock(AuthEventService.class);

        refreshTokenService = new RefreshTokenService(
                refreshTokenRepository,
                userRepository,
                tenantRepository,
                authEventService,
                Duration.ofDays(14),
                Duration.ofSeconds(10),
                clock
        );

        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "secret", "test-jwt-secret-key-that-is-at-least-32-bytes-long");
        jwtUtil.setAccessTokenTtl(Duration.ofMinutes(15));
        jwtUtil.setClock(clock);

        teacher = new User();
        teacher.setId(6L);
        teacher.setUsername("teacher");
        teacher.setFullName("Teacher User");
        teacher.setEmail("teacher@classsight.com");
        teacher.setRole(User.Role.TEACHER);
        teacher.setTenantId(1L);
        teacher.setEnabled(true);

        activeTenant = new Tenant();
        activeTenant.setId(1L);
        activeTenant.setName("Demo Institution");
        activeTenant.setSlug("demo");
        activeTenant.setStatus(Tenant.TenantStatus.ACTIVE);

        when(userRepository.findById(6L)).thenReturn(Optional.of(teacher));
        when(userRepository.findByUsername("teacher")).thenReturn(Optional.of(teacher));
        when(tenantRepository.findById(1L)).thenReturn(Optional.of(activeTenant));
    }

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void jwtIncludesJtiAndExpiresAccordingToInjectedClock() {
        String token1 = jwtUtil.generateToken(teacher);
        String token2 = jwtUtil.generateToken(teacher);
        String jti1 = jwtUtil.getJtiFromToken(token1);
        String jti2 = jwtUtil.getJtiFromToken(token2);
        assertNotNull(jti1);
        assertNotNull(jti2);
        assertNotEquals(jti1, jti2);

        UserDetails ud = org.springframework.security.core.userdetails.User.withUsername("teacher")
                .password("x").roles("TEACHER").build();
        assertTrue(jwtUtil.validateToken(token1, ud));

        clock.advance(Duration.ofMinutes(14));
        assertTrue(jwtUtil.validateToken(token1, ud));

        clock.advance(Duration.ofMinutes(2)); // 16 min total > 15 min TTL
        assertThrows(io.jsonwebtoken.ExpiredJwtException.class, () -> jwtUtil.validateToken(token1, ud));
    }

    @Test
    void refreshTokenIsAtLeast256BitAndOnlySha256HashIsStored() {
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> {
            RefreshToken t = inv.getArgument(0);
            t.setId(100L);
            return t;
        });

        RefreshTokenService.IssuedToken issued = refreshTokenService.issueNewFamily(teacher, "127.0.0.1", "JUnit");
        byte[] decoded = Base64.getUrlDecoder().decode(issued.rawToken());
        assertTrue(decoded.length >= 32, "Refresh token must be >= 256 bits");

        String storedHash = issued.entity().getTokenHash();
        assertEquals(64, storedHash.length());
        assertNotEquals(issued.rawToken(), storedHash);
        assertEquals(RefreshTokenService.sha256Hex(issued.rawToken()), storedHash);
        assertNotNull(issued.entity().getFamilyId());
        assertNull(issued.entity().getParentId());
    }

    @Test
    void refreshRotationAndReuseDetectionWithRaceWindow() {
        Map<String, RefreshToken> byHash = new HashMap<>();
        Map<Long, List<RefreshToken>> byParent = new HashMap<>();
        long[] seq = {1L};

        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> {
            RefreshToken t = inv.getArgument(0);
            if (t.getId() == null) {
                t.setId(seq[0]++);
            }
            byHash.put(t.getTokenHash(), t);
            if (t.getParentId() != null) {
                byParent.computeIfAbsent(t.getParentId(), k -> new ArrayList<>()).add(t);
            }
            return t;
        });
        when(refreshTokenRepository.findByTokenHash(anyString())).thenAnswer(inv -> Optional.ofNullable(byHash.get(inv.getArgument(0))));
        when(refreshTokenRepository.findByParentId(anyLong())).thenAnswer(inv -> byParent.getOrDefault(inv.getArgument(0), List.of()));
        when(refreshTokenRepository.markUsedIfUnused(anyLong(), any(LocalDateTime.class))).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            LocalDateTime usedAt = inv.getArgument(1);
            for (RefreshToken t : byHash.values()) {
                if (Objects.equals(t.getId(), id) && t.getUsedAt() == null && t.getRevokedAt() == null) {
                    t.setUsedAt(usedAt);
                    return 1;
                }
            }
            return 0;
        });
        when(refreshTokenRepository.revokeFamily(any(UUID.class), any(LocalDateTime.class), anyString())).thenAnswer(inv -> {
            UUID fam = inv.getArgument(0);
            LocalDateTime revAt = inv.getArgument(1);
            String reason = inv.getArgument(2);
            int count = 0;
            for (RefreshToken t : byHash.values()) {
                if (fam.equals(t.getFamilyId()) && t.getRevokedAt() == null) {
                    t.setRevokedAt(revAt);
                    t.setRevokedReason(reason);
                    count++;
                }
            }
            return count;
        });

        // 1. Issue T1
        RefreshTokenService.IssuedToken t1 = refreshTokenService.issueNewFamily(teacher, "127.0.0.1", "UA");
        UUID familyId = t1.entity().getFamilyId();

        // 2. Rotate T1 -> T2
        RefreshTokenService.RotationResult r1 = refreshTokenService.rotate(t1.rawToken(), "127.0.0.1", "UA");
        assertInstanceOf(RefreshTokenService.RotationResult.Rotated.class, r1);
        RefreshTokenService.RotationResult.Rotated t2 = (RefreshTokenService.RotationResult.Rotated) r1;
        assertEquals(familyId, t2.entity().getFamilyId());
        assertEquals(t1.entity().getId(), t2.entity().getParentId());
        verify(authEventService).record(eq(1L), eq(6L), eq("teacher"), eq(AuthEvent.EventType.REFRESH), any(), any());

        // 3. Reuse T1 within 10s race window (t + 5s) -> 409 RaceConflict, NO revocation
        clock.advance(Duration.ofSeconds(5));
        RefreshTokenService.RotationResult race = refreshTokenService.rotate(t1.rawToken(), "127.0.0.1", "UA");
        assertInstanceOf(RefreshTokenService.RotationResult.RaceConflict.class, race);
        assertNull(t2.entity().getRevokedAt(), "Race conflict must NOT revoke family");

        // 4. Reuse T1 after 10s race window (t + 11s total) -> ReuseDetected, revokes WHOLE family
        clock.advance(Duration.ofSeconds(6));
        RefreshTokenService.RotationResult reuse = refreshTokenService.rotate(t1.rawToken(), "127.0.0.1", "UA");
        assertInstanceOf(RefreshTokenService.RotationResult.ReuseDetected.class, reuse);
        assertNotNull(t2.entity().getRevokedAt(), "Reuse outside race window must revoke entire family");
        assertEquals("REUSE_DETECTED", t2.entity().getRevokedReason());
        verify(authEventService).record(eq(1L), eq(6L), eq("teacher"), eq(AuthEvent.EventType.REFRESH_REUSE), any(), any());

        // 5. Using T2 now fails because family is revoked
        RefreshTokenService.RotationResult afterRevoke = refreshTokenService.rotate(t2.rawToken(), "127.0.0.1", "UA");
        assertInstanceOf(RefreshTokenService.RotationResult.InvalidOrRevoked.class, afterRevoke);
    }

    @Test
    void suspendedTenantLockedOrExpiredRefreshTokenReturnsInvalid() {
        RefreshToken stored = new RefreshToken();
        stored.setId(55L);
        stored.setUserId(6L);
        stored.setTenantId(1L);
        stored.setFamilyId(UUID.randomUUID());
        stored.setTokenHash(RefreshTokenService.sha256Hex("raw-token-abc"));
        stored.setIssuedAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        stored.setExpiresAt(LocalDateTime.ofInstant(clock.instant().plus(Duration.ofDays(14)), ZoneOffset.UTC));

        when(refreshTokenRepository.findByTokenHash(stored.getTokenHash())).thenReturn(Optional.of(stored));

        // Suspended tenant -> InvalidOrRevoked
        activeTenant.setStatus(Tenant.TenantStatus.SUSPENDED);
        assertInstanceOf(RefreshTokenService.RotationResult.InvalidOrRevoked.class,
                refreshTokenService.rotate("raw-token-abc", "127.0.0.1", "UA"));

        // Active tenant + locked user -> InvalidOrRevoked
        activeTenant.setStatus(Tenant.TenantStatus.ACTIVE);
        teacher.setLockedUntil(LocalDateTime.ofInstant(clock.instant().plus(Duration.ofMinutes(10)), ZoneOffset.UTC));
        assertInstanceOf(RefreshTokenService.RotationResult.InvalidOrRevoked.class,
                refreshTokenService.rotate("raw-token-abc", "127.0.0.1", "UA"));

        // Expired token -> InvalidOrRevoked
        teacher.setLockedUntil(null);
        clock.advance(Duration.ofDays(15));
        assertInstanceOf(RefreshTokenService.RotationResult.InvalidOrRevoked.class,
                refreshTokenService.rotate("raw-token-abc", "127.0.0.1", "UA"));
    }

    @Test
    void cookieFlagsAndFilterRejectLegacyJwtCookie() throws Exception {
        MockEnvironment devEnv = new MockEnvironment();
        AuthCookieService devCookies = new AuthCookieService(devEnv, false, Duration.ofMinutes(15), Duration.ofDays(14));
        assertFalse(devCookies.isSecureCookie());

        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");
        AuthCookieService prodCookies = new AuthCookieService(prodEnv, false, Duration.ofMinutes(15), Duration.ofDays(14));
        assertTrue(prodCookies.isSecureCookie());

        AuthCookieService flagCookies = new AuthCookieService(devEnv, true, Duration.ofMinutes(15), Duration.ofDays(14));
        assertTrue(flagCookies.isSecureCookie());

        MockHttpServletResponse resp = new MockHttpServletResponse();
        prodCookies.addAccessCookie(resp, "jwt-val");
        prodCookies.addRefreshCookie(resp, "ref-val");
        List<String> setCookies = resp.getHeaders("Set-Cookie");
        assertEquals(2, setCookies.size());
        assertTrue(setCookies.get(0).contains("cs_access=jwt-val") && setCookies.get(0).contains("HttpOnly") && setCookies.get(0).contains("SameSite=Lax") && setCookies.get(0).contains("Path=/") && setCookies.get(0).contains("Secure"));
        assertTrue(setCookies.get(1).contains("cs_refresh=ref-val") && setCookies.get(1).contains("HttpOnly") && setCookies.get(1).contains("SameSite=Strict") && setCookies.get(1).contains("Path=/auth") && setCookies.get(1).contains("Secure"));

        // Filter accepts cs_access, ignores legacy jwt cookie
        UserDetailsServiceImpl uds = mock(UserDetailsServiceImpl.class);
        when(uds.loadUserByUsername("teacher")).thenReturn(
                org.springframework.security.core.userdetails.User.withUsername("teacher").password("x").roles("TEACHER").build()
        );
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter();
        ReflectionTestUtils.setField(filter, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(filter, "userDetailsService", uds);
        ReflectionTestUtils.setField(filter, "userRepository", userRepository);

        String validAccess = jwtUtil.generateToken(teacher);

        MockHttpServletRequest legacyReq = new MockHttpServletRequest("GET", "/auth/me");
        legacyReq.setCookies(new Cookie("jwt", validAccess));
        filter.doFilter(legacyReq, new MockHttpServletResponse(), mock(FilterChain.class));
        assertNull(SecurityContextHolder.getContext().getAuthentication(), "Legacy jwt cookie must not authenticate");

        MockHttpServletRequest csReq = new MockHttpServletRequest("GET", "/auth/me");
        csReq.setCookies(new Cookie("cs_access", validAccess));
        filter.doFilter(csReq, new MockHttpServletResponse(), mock(FilterChain.class));
        assertNotNull(SecurityContextHolder.getContext().getAuthentication(), "cs_access cookie must authenticate");
    }

    @Test
    void authControllerRefreshLogoutAndLogoutAll() throws Exception {
        AuthController controller = new AuthController();
        MockEnvironment env = new MockEnvironment();
        AuthCookieService cookieService = new AuthCookieService(env, false, Duration.ofMinutes(15), Duration.ofDays(14));
        ClientIpResolver ipResolver = new ClientIpResolver("");

        ReflectionTestUtils.setField(controller, "userRepository", userRepository);
        ReflectionTestUtils.setField(controller, "tenantRepository", tenantRepository);
        ReflectionTestUtils.setField(controller, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(controller, "authCookieService", cookieService);
        ReflectionTestUtils.setField(controller, "refreshTokenService", refreshTokenService);
        ReflectionTestUtils.setField(controller, "authEventService", authEventService);
        ReflectionTestUtils.setField(controller, "clientIpResolver", ipResolver);
        ReflectionTestUtils.setField(controller, "authRateLimiter",
                new AuthRateLimiter(100, Duration.ofMinutes(1), 100, Duration.ofMinutes(1), 100, Duration.ofMinutes(1), clock));

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

        // Missing cookie -> 401
        mockMvc.perform(post("/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("REFRESH_INVALID")));

        // Valid refresh via mocked repository
        RefreshToken existing = new RefreshToken();
        existing.setId(10L);
        existing.setUserId(6L);
        existing.setTenantId(1L);
        existing.setFamilyId(UUID.randomUUID());
        existing.setTokenHash(RefreshTokenService.sha256Hex("valid-refresh-1"));
        existing.setIssuedAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        existing.setExpiresAt(LocalDateTime.ofInstant(clock.instant().plus(Duration.ofDays(14)), ZoneOffset.UTC));
        when(refreshTokenRepository.findByTokenHash(existing.getTokenHash())).thenReturn(Optional.of(existing));
        when(refreshTokenRepository.markUsedIfUnused(eq(10L), any())).thenReturn(1);
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> {
            RefreshToken t = inv.getArgument(0);
            t.setId(11L);
            return t;
        });

        MvcResult res = mockMvc.perform(post("/auth/refresh").cookie(new Cookie("cs_refresh", "valid-refresh-1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username", is("teacher")))
                .andReturn();
        List<String> cookies = res.getResponse().getHeaders("Set-Cookie");
        assertTrue(cookies.stream().anyMatch(c -> c.startsWith("cs_access=")));
        assertTrue(cookies.stream().anyMatch(c -> c.startsWith("cs_refresh=")));

        // Logout clears cookies and revokes family
        mockMvc.perform(post("/auth/logout").cookie(new Cookie("cs_refresh", "valid-refresh-1")))
                .andExpect(status().isOk());
        verify(refreshTokenRepository).revokeFamily(eq(existing.getFamilyId()), any(), eq("LOGOUT"));

        // GET logout also works for legacy pages
        mockMvc.perform(get("/auth/logout"))
                .andExpect(status().isOk());

        // Logout-all revokes all families for user
        org.springframework.security.core.userdetails.User principal =
                new org.springframework.security.core.userdetails.User("teacher", "x", List.of());
        Authentication auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        mockMvc.perform(post("/auth/logout-all").principal(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("logged_out_all")));
        verify(refreshTokenRepository).revokeAllForUser(eq(6L), any(), eq("LOGOUT_ALL"));
    }
}
