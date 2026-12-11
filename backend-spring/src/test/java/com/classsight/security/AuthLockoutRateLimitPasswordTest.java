package com.classsight.security;

import com.classsight.controller.AdminUserController;
import com.classsight.controller.AuthController;
import com.classsight.controller.GlobalApiExceptionHandler;
import com.classsight.entity.AuthEvent;
import com.classsight.entity.RefreshToken;
import com.classsight.entity.Tenant;
import com.classsight.entity.User;
import com.classsight.repository.AuthEventRepository;
import com.classsight.repository.TenantRepository;
import com.classsight.repository.UserRepository;
import com.classsight.service.AuthEventService;
import com.classsight.service.AuthService;
import com.classsight.service.RefreshTokenService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.*;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuthLockoutRateLimitPasswordTest {

    private static class MutableClock extends Clock {
        private final AtomicReference<Instant> instant;

        MutableClock(Instant initial) {
            this.instant = new AtomicReference<>(initial);
        }

        void advance(Duration d) {
            instant.updateAndGet(cur -> cur.plus(d));
        }

        @Override
        public ZoneId getZone() { return ZoneOffset.UTC; }

        @Override
        public Clock withZone(ZoneId zone) { return this; }

        @Override
        public Instant instant() { return instant.get(); }
    }

    private MutableClock clock;
    private UserRepository userRepository;
    private TenantRepository tenantRepository;
    private RefreshTokenService refreshTokenService;
    private AuthEventService authEventService;
    private PasswordUpgradeService passwordUpgradeService;
    private JwtUtil jwtUtil;
    private AuthService authService;
    private User teacher;
    private Tenant tenantA;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-09T12:00:00Z"));
        userRepository = mock(UserRepository.class);
        tenantRepository = mock(TenantRepository.class);
        refreshTokenService = mock(RefreshTokenService.class);
        authEventService = mock(AuthEventService.class);
        passwordUpgradeService = new PasswordUpgradeService(10);

        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "secret", "test-jwt-secret-key-that-is-at-least-32-bytes-long");
        jwtUtil.setClock(clock);

        authService = new AuthService(
                userRepository,
                tenantRepository,
                passwordUpgradeService,
                jwtUtil,
                refreshTokenService,
                authEventService,
                5,
                Duration.ofMinutes(15),
                Duration.ofMinutes(15),
                clock
        );

        teacher = new User();
        teacher.setId(6L);
        teacher.setUsername("teacher");
        teacher.setEmail("teacher@classsight.com");
        teacher.setFullName("Teacher User");
        teacher.setRole(User.Role.TEACHER);
        teacher.setTenantId(1L);
        teacher.setEnabled(true);
        teacher.setPassword(new BCryptPasswordEncoder(10).encode("teacher123"));
        teacher.setEmailVerified(true);

        tenantA = new Tenant();
        tenantA.setId(1L);
        tenantA.setName("Demo");
        tenantA.setSlug("demo");
        tenantA.setStatus(Tenant.TenantStatus.ACTIVE);

        when(userRepository.findByUsername("teacher")).thenReturn(Optional.of(teacher));
        when(userRepository.findById(6L)).thenReturn(Optional.of(teacher));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(tenantRepository.findById(1L)).thenReturn(Optional.of(tenantA));

        RefreshToken rt = new RefreshToken();
        rt.setId(1L);
        rt.setFamilyId(UUID.randomUUID());
        when(refreshTokenService.issueNewFamily(any(), any(), any()))
                .thenReturn(new RefreshTokenService.IssuedToken("raw-refresh-xyz", rt));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void fiveFailuresLockAccountAndClockExpiryUnlocks() {
        for (int i = 1; i <= 4; i++) {
            assertInstanceOf(AuthService.LoginOutcome.Failure.class,
                    authService.authenticate("teacher", "wrong", "127.0.0.1", "UA"));
            assertEquals(i, teacher.getFailedLoginCount());
            assertNull(teacher.getLockedUntil());
        }

        // 5th failure triggers lock
        assertInstanceOf(AuthService.LoginOutcome.Failure.class,
                authService.authenticate("teacher", "wrong", "127.0.0.1", "UA"));
        assertEquals(5, teacher.getFailedLoginCount());
        assertNotNull(teacher.getLockedUntil());
        verify(authEventService).record(eq(1L), eq(6L), eq("teacher"), eq(AuthEvent.EventType.LOCKED), any(), any());

        // Correct password still fails while locked
        assertInstanceOf(AuthService.LoginOutcome.Failure.class,
                authService.authenticate("teacher", "teacher123", "127.0.0.1", "UA"));

        // Advance past 15m lock duration -> succeeds and resets counters
        clock.advance(Duration.ofMinutes(16));
        assertInstanceOf(AuthService.LoginOutcome.Success.class,
                authService.authenticate("teacher", "teacher123", "127.0.0.1", "UA"));
        assertEquals(0, teacher.getFailedLoginCount());
        assertNull(teacher.getLockedUntil());
        assertNull(teacher.getLastFailedLoginAt());
    }

    @Test
    void unknownWrongAndLockedReturnIdenticalGeneric401AndUseConstantTimePath() throws Exception {
        PasswordUpgradeService spyUpgrade = spy(passwordUpgradeService);
        AuthService spiedAuth = new AuthService(
                userRepository, tenantRepository, spyUpgrade, jwtUtil, refreshTokenService,
                authEventService, 5, Duration.ofMinutes(15), Duration.ofMinutes(15), clock
        );
        when(userRepository.findByUsername("nobody")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("nobody")).thenReturn(Optional.empty());

        AuthController controller = new AuthController();
        ReflectionTestUtils.setField(controller, "authService", spiedAuth);
        ReflectionTestUtils.setField(controller, "authRateLimiter",
                new AuthRateLimiter(100, Duration.ofMinutes(1), 100, Duration.ofMinutes(1), 100, Duration.ofMinutes(1), clock));
        ReflectionTestUtils.setField(controller, "clientIpResolver", new ClientIpResolver(""));
        ReflectionTestUtils.setField(controller, "authCookieService",
                new AuthCookieService(new MockEnvironment(), false, Duration.ofMinutes(15), Duration.ofDays(14)));

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

        MvcResult unknownRes = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usernameOrEmail\":\"nobody\",\"password\":\"bad\"}"))
                .andExpect(status().isUnauthorized())
                .andReturn();

        MvcResult wrongRes = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usernameOrEmail\":\"teacher\",\"password\":\"bad\"}"))
                .andExpect(status().isUnauthorized())
                .andReturn();

        teacher.setLockedUntil(LocalDateTime.ofInstant(clock.instant().plus(Duration.ofMinutes(10)), ZoneOffset.UTC));
        MvcResult lockedRes = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usernameOrEmail\":\"teacher\",\"password\":\"teacher123\"}"))
                .andExpect(status().isUnauthorized())
                .andReturn();

        assertEquals(unknownRes.getResponse().getContentAsString(), wrongRes.getResponse().getContentAsString());
        assertEquals(wrongRes.getResponse().getContentAsString(), lockedRes.getResponse().getContentAsString());
        verify(spyUpgrade, times(2)).runDummyMatch(anyString()); // unknown + locked both ran dummy BCrypt
    }

    @Test
    void adminUnlockIsTenantScopedAndRecordsEvent() throws Exception {
        teacher.setFailedLoginCount(5);
        teacher.setLockedUntil(LocalDateTime.ofInstant(clock.instant().plus(Duration.ofMinutes(10)), ZoneOffset.UTC));

        User foreignUser = new User();
        foreignUser.setId(99L);
        foreignUser.setUsername("foreign");
        foreignUser.setTenantId(2L);
        when(userRepository.findById(99L)).thenReturn(Optional.of(foreignUser));

        AuthEventRepository eventRepo = mock(AuthEventRepository.class);
        AdminUserController controller = new AdminUserController(
                userRepository, eventRepo, authEventService, new ClientIpResolver("")
        );
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .build();

        // Cross-tenant admin -> 404
        TenantContext.set(2L, "INSTITUTION_ADMIN");
        mockMvc.perform(post("/admin/users/6/unlock"))
                .andExpect(status().isNotFound());
        assertNotNull(teacher.getLockedUntil());

        // Same-tenant admin -> 200 and unlocks
        TenantContext.set(1L, "INSTITUTION_ADMIN");
        mockMvc.perform(post("/admin/users/6/unlock"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("unlocked")))
                .andExpect(jsonPath("$.userId", is(6)));
        assertEquals(0, teacher.getFailedLoginCount());
        assertNull(teacher.getLockedUntil());
        verify(authEventService).record(eq(1L), eq(6L), eq("teacher"), eq(AuthEvent.EventType.UNLOCKED), any(), any());

        // Auth events read is tenant-scoped
        AuthEvent ev = new AuthEvent();
        ev.setId(1L);
        ev.setTenantId(1L);
        ev.setType(AuthEvent.EventType.UNLOCKED);
        ev.setUsernameAttempted("teacher");
        when(eventRepo.findTop100ByTenantIdOrderByCreatedAtDesc(1L)).thenReturn(List.of(ev));

        mockMvc.perform(get("/admin/auth-events"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type", is("UNLOCKED")));
    }

    @Test
    void rateLimiterEnforcesIpAndUsernameAndSetsRetryAfter() throws Exception {
        AuthRateLimiter limiter = new AuthRateLimiter(
                5, Duration.ofMinutes(1),
                2, Duration.ofMinutes(1),
                3, Duration.ofMinutes(1),
                clock
        );

        // Per-username limit = 2
        assertTrue(limiter.checkLogin("10.0.0.1", "Alice").allowed());
        assertTrue(limiter.checkLogin("10.0.0.1", "alice").allowed());
        AuthRateLimiter.RateLimitResult userBlocked = limiter.checkLogin("10.0.0.1", "ALICE");
        assertFalse(userBlocked.allowed());
        assertTrue(userBlocked.retryAfterSeconds() >= 1);

        // Another username on same IP still works until IP limit (5) is exhausted
        assertTrue(limiter.checkLogin("10.0.0.1", "bob").allowed());
        assertTrue(limiter.checkLogin("10.0.0.1", "carol").allowed());
        AuthRateLimiter.RateLimitResult ipBlocked = limiter.checkLogin("10.0.0.1", "dave");
        assertFalse(ipBlocked.allowed());
        assertTrue(ipBlocked.retryAfterSeconds() >= 1);

        // Refresh IP limit = 3
        assertTrue(limiter.checkRefresh("10.0.0.2").allowed());
        assertTrue(limiter.checkRefresh("10.0.0.2").allowed());
        assertTrue(limiter.checkRefresh("10.0.0.2").allowed());
        assertFalse(limiter.checkRefresh("10.0.0.2").allowed());

        // Controller returns 429 + Retry-After header when exhausted (before clock advance refills)
        AuthController controller = new AuthController();
        ReflectionTestUtils.setField(controller, "authService", authService);
        ReflectionTestUtils.setField(controller, "authRateLimiter", limiter);
        ReflectionTestUtils.setField(controller, "clientIpResolver", new ClientIpResolver(""));
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usernameOrEmail\":\"alice\",\"password\":\"x\"}")
                        .with(req -> { req.setRemoteAddr("10.0.0.1"); return req; }))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));

        // Advance clock 61s -> refills
        clock.advance(Duration.ofSeconds(61));
        assertTrue(limiter.checkRefresh("10.0.0.2").allowed());
    }

    @Test
    void clientIpResolverTrustsXForwardedForOnlyFromTrustedProxies() {
        ClientIpResolver noProxy = new ClientIpResolver("");
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("192.168.1.50");
        req.addHeader("X-Forwarded-For", "203.0.113.9");
        assertEquals("192.168.1.50", noProxy.resolve(req));

        ClientIpResolver trusted = new ClientIpResolver("10.0.0.0/8, 172.16.0.1");
        MockHttpServletRequest untrustedReq = new MockHttpServletRequest();
        untrustedReq.setRemoteAddr("192.168.1.50");
        untrustedReq.addHeader("X-Forwarded-For", "203.0.113.9");
        assertEquals("192.168.1.50", trusted.resolve(untrustedReq));

        MockHttpServletRequest proxiedReq = new MockHttpServletRequest();
        proxiedReq.setRemoteAddr("10.1.2.3");
        proxiedReq.addHeader("X-Forwarded-For", "198.51.100.42, 10.1.2.4");
        assertEquals("198.51.100.42", trusted.resolve(proxiedReq));
    }

    @Test
    void passwordUpgradeDetectsWeakHashesAndRehashesTransparentlyOnLogin() {
        String weakBcrypt = new BCryptPasswordEncoder(4).encode("teacher123");
        assertTrue(passwordUpgradeService.needsRehash(weakBcrypt));
        assertTrue(passwordUpgradeService.needsRehash("{noop}teacher123"));
        assertFalse(passwordUpgradeService.needsRehash(new BCryptPasswordEncoder(10).encode("teacher123")));
        assertFalse(passwordUpgradeService.needsRehash("$argon2id$v=19$m=65536,t=3,p=1$salt$hash"));

        // Transparent upgrade on successful login from weak BCrypt(4)
        teacher.setPassword(weakBcrypt);
        AuthService.LoginOutcome outcome = authService.authenticate("teacher", "teacher123", "127.0.0.1", "UA");
        assertInstanceOf(AuthService.LoginOutcome.Success.class, outcome);
        assertFalse(passwordUpgradeService.needsRehash(teacher.getPassword()));
        assertTrue(passwordUpgradeService.matches("teacher123", teacher.getPassword()));

        // Transparent upgrade from {noop}
        teacher.setPassword("{noop}teacher123");
        AuthService.LoginOutcome noopOutcome = authService.authenticate("teacher", "teacher123", "127.0.0.1", "UA");
        assertInstanceOf(AuthService.LoginOutcome.Success.class, noopOutcome);
        assertFalse(passwordUpgradeService.needsRehash(teacher.getPassword()));
    }
}
