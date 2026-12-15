package com.classsight.service;

import com.classsight.entity.*;
import com.classsight.exception.ForbiddenException;
import com.classsight.repository.*;
import com.classsight.security.PasswordUpgradeService;
import com.classsight.security.SecureTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class B1cServicesTest {

    private TenantRepository tenantRepository;
    private UserRepository userRepository;
    private EmailVerificationTokenRepository verificationTokenRepository;
    private PasswordResetTokenRepository resetTokenRepository;
    private InviteRepository inviteRepository;
    private EmailOutboxService emailOutboxService;
    private AuthEventService authEventService;
    private PasswordUpgradeService passwordUpgradeService;
    private RefreshTokenService refreshTokenService;
    private PlatformTransactionManager transactionManager;
    private Clock clock;

    @BeforeEach
    void setUp() {
        tenantRepository = mock(TenantRepository.class);
        userRepository = mock(UserRepository.class);
        verificationTokenRepository = mock(EmailVerificationTokenRepository.class);
        resetTokenRepository = mock(PasswordResetTokenRepository.class);
        inviteRepository = mock(InviteRepository.class);
        emailOutboxService = mock(EmailOutboxService.class);
        authEventService = mock(AuthEventService.class);
        passwordUpgradeService = new PasswordUpgradeService(10);
        refreshTokenService = mock(RefreshTokenService.class);
        transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        clock = Clock.systemUTC();
    }

    // ---------- slug generation ----------

    @Test
    void slugifyProducesCleanSlugsAndCandidateHasRandomSuffix() {
        assertEquals("demo-institution", SignupService.slugify("Demo Institution!", 40));
        assertEquals("", SignupService.slugify("!!!", 40));
        assertEquals("", SignupService.slugify(null, 40));

        String candidate = SignupService.candidateSlug("Demo Institution");
        assertTrue(candidate.matches("demo-institution-[a-z0-9]{6}"));
        // reserved/system slugs fall back to institution-*
        assertTrue(SignupService.candidateSlug("Admin").startsWith("institution-"));
        assertTrue(SignupService.candidateSlug("   ").startsWith("institution-"));

        // collision-safety: many candidates are unique
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < 500; i++) {
            assertTrue(seen.add(SignupService.candidateSlug("Same Name")));
        }
    }

    // ---------- invite role authorization ----------

    @Test
    void inviteRoleRulesEnforced() {
        assertDoesNotThrow(() -> InviteService.assertCanInvite("INSTITUTION_ADMIN", "INSTITUTION_ADMIN"));
        assertDoesNotThrow(() -> InviteService.assertCanInvite("INSTITUTION_ADMIN", "HOD"));
        assertDoesNotThrow(() -> InviteService.assertCanInvite("INSTITUTION_ADMIN", "TEACHER"));
        assertDoesNotThrow(() -> InviteService.assertCanInvite("INSTITUTION_ADMIN", "STUDENT"));
        assertDoesNotThrow(() -> InviteService.assertCanInvite("HOD", "TEACHER"));
        assertDoesNotThrow(() -> InviteService.assertCanInvite("HOD", "STUDENT"));

        assertThrows(ForbiddenException.class, () -> InviteService.assertCanInvite("HOD", "INSTITUTION_ADMIN"));
        assertThrows(ForbiddenException.class, () -> InviteService.assertCanInvite("HOD", "HOD"));
        assertThrows(ForbiddenException.class, () -> InviteService.assertCanInvite("TEACHER", "STUDENT"));
        assertThrows(ForbiddenException.class, () -> InviteService.assertCanInvite("STUDENT", "TEACHER"));
        // PLATFORM_OWNER can never be invited
        assertThrows(IllegalArgumentException.class, () -> InviteService.assertCanInvite("INSTITUTION_ADMIN", "PLATFORM_OWNER"));
        assertThrows(IllegalArgumentException.class, () -> InviteService.assertCanInvite("HOD", "PLATFORM_OWNER"));
    }

    // ---------- signup ----------

    @Test
    void signupDuplicateIsIndistinguishableAndSendsAccountExists() {
        SignupService service = new SignupService(
                tenantRepository, userRepository, verificationTokenRepository,
                emailOutboxService, authEventService, passwordUpgradeService,
                transactionManager, clock);

        User existing = new User();
        existing.setId(42L);
        existing.setUsername("existing");
        existing.setEmail("dup@school.edu");
        existing.setFullName("Existing User");
        existing.setTenantId(7L);
        existing.setRole(User.Role.TEACHER);
        when(userRepository.findByEmail("dup@school.edu")).thenReturn(Optional.of(existing));

        SignupService.SignupResult result = service.signup(
                "New Inst", "Dup Name", "dup@school.edu", "SomeStrongPass1!", "1.2.3.4", "UA");

        assertEquals(SignupService.SignupKind.DUPLICATE, result.kind());
        // No tenant/user created; account-exists notice queued to the EXISTING address
        verify(tenantRepository, never()).saveAndFlush(any());
        verify(userRepository, never()).save(any(User.class));
        verify(emailOutboxService).enqueue(eq(7L), eq("dup@school.edu"), eq("account-exists"), anyMap(), isNull());
        verify(authEventService, never()).record(any(), any(), any(), eq(AuthEvent.EventType.SIGNUP), any(), any());
    }

    @Test
    void signupCreatesTenantUserAndVerificationTokenWithSlugRetry() {
        SignupService service = new SignupService(
                tenantRepository, userRepository, verificationTokenRepository,
                emailOutboxService, authEventService, passwordUpgradeService,
                transactionManager, clock);

        when(userRepository.findByEmail("new@school.edu")).thenReturn(Optional.empty());
        when(userRepository.findByUsername(anyString())).thenReturn(Optional.empty());
        when(userRepository.existsByUsername(anyString())).thenReturn(false);
        when(userRepository.existsByEmail(anyString())).thenReturn(false);

        Tenant tenant = new Tenant();
        tenant.setId(55L);
        tenant.setName("Fresh Inst");
        tenant.setSlug("fresh-inst-abc123");
        tenant.setStatus(Tenant.TenantStatus.ACTIVE);
        // First slug insert collides; retry with a new slug succeeds.
        when(tenantRepository.saveAndFlush(any(Tenant.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate slug"))
                .thenReturn(tenant);

        User savedUser = new User();
        savedUser.setId(99L);
        savedUser.setUsername("fresh-name");
        savedUser.setEmail("new@school.edu");
        savedUser.setTenantId(55L);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            if (u.getId() == null) u.setId(99L);
            return u;
        });

        SignupService.SignupResult result = service.signup(
                "Fresh Inst", "Fresh Name", "new@school.edu", "NewStrongPass1!", "1.2.3.4", "UA");

        assertEquals(SignupService.SignupKind.CREATED, result.kind());
        assertEquals(55L, result.tenantId());
        assertEquals(99L, result.userId());
        // slug retried: two insert attempts with different slugs
        verify(tenantRepository, times(2)).saveAndFlush(any(Tenant.class));
        verify(verificationTokenRepository).save(argThat(t ->
                t.getTokenHash() != null && t.getTokenHash().length() == 64
                        && t.getExpiresAt().isAfter(LocalDateTime.now(ZoneOffset.UTC))));
        // verification email enqueued with encrypted secret, payload has NO token
        verify(emailOutboxService).enqueue(eq(55L), eq("new@school.edu"), eq("verification"),
                argThat((Map<String, String> m) -> m.containsKey("actionPath")
                        && m.values().stream().noneMatch(v -> v.contains("token=") && v.length() > 40)),
                argThat(s -> s != null && s.length() == 43));
        verify(authEventService).record(eq(55L), eq(99L), any(), eq(AuthEvent.EventType.SIGNUP), eq("1.2.3.4"), eq("UA"));
    }

    @Test
    void signupSameNameDifferentEmailCreatesAccountWithSuffixedUsername() {
        SignupService service = new SignupService(
                tenantRepository, userRepository, verificationTokenRepository,
                emailOutboxService, authEventService, passwordUpgradeService,
                transactionManager, clock);

        when(userRepository.findByEmail("second@school.edu")).thenReturn(Optional.empty());
        // Base username "same-name" is taken by an unrelated account; suffix must be used.
        when(userRepository.existsByUsername("same-name")).thenReturn(true);
        when(userRepository.existsByUsername("same-name-1")).thenReturn(false);

        Tenant tenant = new Tenant();
        tenant.setId(56L);
        tenant.setName("Second Inst");
        tenant.setSlug("second-inst-xyz");
        tenant.setStatus(Tenant.TenantStatus.ACTIVE);
        when(tenantRepository.saveAndFlush(any(Tenant.class))).thenReturn(tenant);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        SignupService.SignupResult result = service.signup(
                "Second Inst", "Same Name", "second@school.edu", "SecondStrong1!", "1.2.3.4", "UA");

        assertEquals(SignupService.SignupKind.CREATED, result.kind());
        verify(userRepository).save(argThat(u -> "same-name-1".equals(u.getUsername())));
        verify(emailOutboxService).enqueue(eq(56L), eq("second@school.edu"), eq("verification"), anyMap(), any());
    }

    @Test
    void signupRejectsWeakPassword() {
        SignupService service = new SignupService(
                tenantRepository, userRepository, verificationTokenRepository,
                emailOutboxService, authEventService, passwordUpgradeService,
                transactionManager, clock);
        when(userRepository.findByEmail("x@school.edu")).thenReturn(Optional.empty());
        when(userRepository.findByUsername(anyString())).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> service.signup(
                "Inst", "Name", "x@school.edu", "password", "1.2.3.4", "UA"));
        verify(tenantRepository, never()).saveAndFlush(any());
    }

    // ---------- email verification token single-use ----------

    @Test
    void verifyEmailTokenIsSingleUseAndGenericOnFailure() {
        EmailVerificationService service = new EmailVerificationService(
                userRepository, verificationTokenRepository, emailOutboxService,
                authEventService, clock);

        User user = new User();
        user.setId(5L);
        user.setUsername("u1");
        user.setEmail("u1@school.edu");
        user.setTenantId(3L);
        user.setEmailVerified(false);

        String raw = SecureTokens.generate();
        EmailVerificationToken token = new EmailVerificationToken();
        token.setId(11L);
        token.setUserId(5L);
        token.setTokenHash(SecureTokens.hash(raw));
        token.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusHours(1));
        token.setUsedAt(null);

        when(verificationTokenRepository.findByTokenHash(SecureTokens.hash(raw)))
                .thenReturn(Optional.of(token));
        when(userRepository.findById(5L)).thenReturn(Optional.of(user));
        when(verificationTokenRepository.markUsedIfUnused(eq(11L), any())).thenReturn(1);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        assertTrue(service.verify(raw, "ip", "ua"));
        assertTrue(user.getEmailVerified());
        verify(authEventService).record(eq(3L), eq(5L), eq("u1"), eq(AuthEvent.EventType.EMAIL_VERIFIED), any(), any());

        // Second use: token now has usedAt set -> generic failure, no event
        token.setUsedAt(LocalDateTime.now(ZoneOffset.UTC));
        assertFalse(service.verify(raw, "ip", "ua"));

        // Unknown token -> same generic failure
        assertFalse(service.verify("garbage", "ip", "ua"));

        // Expired token -> failure
        EmailVerificationToken expired = new EmailVerificationToken();
        expired.setId(12L);
        expired.setUserId(5L);
        expired.setTokenHash(SecureTokens.hash("expiredtok"));
        expired.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1));
        when(verificationTokenRepository.findByTokenHash(SecureTokens.hash("expiredtok")))
                .thenReturn(Optional.of(expired));
        assertFalse(service.verify("expiredtok", "ip", "ua"));

        // Concurrent claim lost (markUsedIfUnused -> 0) -> failure
        EmailVerificationToken raced = new EmailVerificationToken();
        raced.setId(13L);
        raced.setUserId(5L);
        raced.setTokenHash(SecureTokens.hash("racedtok"));
        raced.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusHours(1));
        when(verificationTokenRepository.findByTokenHash(SecureTokens.hash("racedtok")))
                .thenReturn(Optional.of(raced));
        when(verificationTokenRepository.markUsedIfUnused(eq(13L), any())).thenReturn(0);
        assertFalse(service.verify("racedtok", "ip", "ua"));
    }

    // ---------- password reset ----------

    @Test
    void resetPasswordRevokesSessionsClearsLockoutAndIsSingleUse() {
        PasswordResetService service = new PasswordResetService(
                userRepository, resetTokenRepository, emailOutboxService,
                authEventService, refreshTokenService, passwordUpgradeService, clock);

        User user = new User();
        user.setId(8L);
        user.setUsername("resetme");
        user.setEmail("reset@school.edu");
        user.setTenantId(2L);
        user.setFailedLoginCount(5);
        user.setLockedUntil(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(10));

        String raw = SecureTokens.generate();
        PasswordResetToken token = new PasswordResetToken();
        token.setId(21L);
        token.setUserId(8L);
        token.setTokenHash(SecureTokens.hash(raw));
        token.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(30));

        when(resetTokenRepository.findByTokenHash(SecureTokens.hash(raw))).thenReturn(Optional.of(token));
        when(userRepository.findById(8L)).thenReturn(Optional.of(user));
        when(resetTokenRepository.markUsedIfUnused(eq(21L), any())).thenReturn(1);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        User result = service.resetPassword(raw, "BrandNewStrong1!", "ip", "ua");
        assertSame(user, result);
        assertEquals(0, user.getFailedLoginCount());
        assertNull(user.getLockedUntil());
        assertNull(user.getLastFailedLoginAt());
        assertTrue(passwordUpgradeService.matches("BrandNewStrong1!", user.getPassword()));
        verify(refreshTokenService).revokeAllForUser(eq(user), eq("ip"), eq("ua"));
        verify(authEventService).record(eq(2L), eq(8L), eq("resetme"), eq(AuthEvent.EventType.PASSWORD_RESET_DONE), any(), any());
        verify(emailOutboxService).enqueue(eq(2L), eq("reset@school.edu"), eq("password-changed"), anyMap(), isNull());

        // Used token -> generic failure
        token.setUsedAt(LocalDateTime.now(ZoneOffset.UTC));
        assertThrows(IllegalArgumentException.class,
                () -> service.resetPassword(raw, "BrandNewStrong1!", "ip", "ua"));
        // Garbage token -> same failure
        assertThrows(IllegalArgumentException.class,
                () -> service.resetPassword("nope", "BrandNewStrong1!", "ip", "ua"));
        // Weak new password -> policy failure before token is consumed
        PasswordResetToken fresh = new PasswordResetToken();
        fresh.setId(22L);
        fresh.setUserId(8L);
        fresh.setTokenHash(SecureTokens.hash("freshraw"));
        fresh.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(30));
        when(resetTokenRepository.findByTokenHash(SecureTokens.hash("freshraw"))).thenReturn(Optional.of(fresh));
        assertThrows(IllegalArgumentException.class,
                () -> service.resetPassword("freshraw", "weak", "ip", "ua"));
        verify(resetTokenRepository, never()).markUsedIfUnused(eq(22L), any());
    }
}
