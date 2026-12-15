package com.classsight.service;

import com.classsight.entity.AuthEvent;
import com.classsight.entity.EmailVerificationToken;
import com.classsight.entity.Tenant;
import com.classsight.entity.User;
import com.classsight.repository.EmailVerificationTokenRepository;
import com.classsight.repository.TenantRepository;
import com.classsight.repository.UserRepository;
import com.classsight.security.PasswordPolicy;
import com.classsight.security.PasswordUpgradeService;
import com.classsight.security.SecureTokens;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Institution self-service signup: creates a new ACTIVE tenant (collision-safe slug)
 * plus its first INSTITUTION_ADMIN user with email_verified=false, then queues the
 * verification email through the outbox.
 *
 * Enumeration safety: the controller always returns 201 {"status":"accepted"}.
 * A duplicate email/username creates nothing and instead queues an "account-exists"
 * notice to the EXISTING account's address; a dummy BCrypt match preserves timing.
 */
@Service
public class SignupService {

    public enum SignupKind { CREATED, DUPLICATE }

    public record SignupResult(SignupKind kind, Long tenantId, Long userId) {}

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String SLUG_ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789";
    private static final Set<String> RESERVED_SLUGS = Set.of(
            "admin", "api", "app", "auth", "login", "signup", "www", "mail", "support",
            "demo", "classsight", "static", "assets", "health", "status");
    private static final Duration VERIFICATION_TTL = Duration.ofHours(24);

    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final EmailVerificationTokenRepository verificationTokenRepository;
    private final EmailOutboxService emailOutboxService;
    private final AuthEventService authEventService;
    private final PasswordUpgradeService passwordUpgradeService;
    private final TransactionTemplate tenantTxTemplate;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    private PlanService planService;

    public SignupService(
            TenantRepository tenantRepository,
            UserRepository userRepository,
            EmailVerificationTokenRepository verificationTokenRepository,
            EmailOutboxService emailOutboxService,
            AuthEventService authEventService,
            PasswordUpgradeService passwordUpgradeService,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.tenantRepository = tenantRepository;
        this.userRepository = userRepository;
        this.verificationTokenRepository = verificationTokenRepository;
        this.emailOutboxService = emailOutboxService;
        this.authEventService = authEventService;
        this.passwordUpgradeService = passwordUpgradeService;
        this.tenantTxTemplate = new TransactionTemplate(transactionManager);
        this.tenantTxTemplate.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Transactional
    public SignupResult signup(String institutionName, String adminName, String email,
                               String password, String ip, String userAgent) {
        return signup(institutionName, adminName, email, password, ip, userAgent, null, null, null);
    }

    @Transactional
    public SignupResult signup(String institutionName, String adminName, String email,
                               String password, String ip, String userAgent,
                               String institutionType, String city, String state) {
        String normEmail = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        String normName = adminName == null ? "" : adminName.trim();
        String normInstitution = institutionName == null ? "" : institutionName.trim();

        // Dedupe is by email only. Usernames are name-derived, so two different
        // people can share a name; allocateUsername() suffixes collisions instead
        // of silently treating the second signup as a duplicate.
        Optional<User> existingByEmail = userRepository.findByEmail(normEmail);

        if (existingByEmail.isPresent()) {
            User existing = existingByEmail.get();
            // Timing parity with the success path (which performs a real BCrypt encode).
            passwordUpgradeService.runDummyMatch(password);
            emailOutboxService.enqueue(existing.getTenantId(), existing.getEmail(), "account-exists",
                    Map.of(
                            "name", existing.getFullName() == null ? "" : existing.getFullName(),
                            "actionPath", "/login"
                    ),
                    null);
            return new SignupResult(SignupKind.DUPLICATE, existing.getTenantId(), existing.getId());
        }

        String username = allocateUsername(normName, normEmail);
        String policyViolation = PasswordPolicy.violation(password, normEmail, username);
        if (policyViolation != null) {
            throw new IllegalArgumentException("Password does not meet the policy (" + policyViolation + ")");
        }

        Tenant tenant = createTenantWithRetry(normInstitution, institutionType, city, state);
        if (planService != null) planService.initializeTenant(tenant.getId(), "essential");

        User admin = new User();
        admin.setUsername(username);
        admin.setPassword(passwordUpgradeService.encodeStrong(password));
        admin.setFullName(normName.isEmpty() ? username : normName);
        admin.setEmail(normEmail);
        admin.setRole(User.Role.INSTITUTION_ADMIN);
        admin.setTenantId(tenant.getId());
        admin.setEnabled(true);
        admin.setEmailVerified(false);
        admin.setMustChangePassword(false);
        User savedUser = userRepository.save(admin);

        issueVerificationToken(savedUser);

        authEventService.record(tenant.getId(), savedUser.getId(), savedUser.getUsername(),
                AuthEvent.EventType.SIGNUP, ip, userAgent);

        return new SignupResult(SignupKind.CREATED, tenant.getId(), savedUser.getId());
    }

    /**
     * Creates the tenant in its own REQUIRES_NEW transaction, retrying with a fresh
     * random slug suffix on unique-violation so concurrent signups cannot collide.
     */
    private Tenant createTenantWithRetry(String institutionName, String institutionType, String city, String state) {
        RuntimeException lastFailure = null;
        for (int attempt = 0; attempt < 10; attempt++) {
            String slug = candidateSlug(institutionName);
            try {
                return tenantTxTemplate.execute(status -> {
                    Tenant tenant = new Tenant();
                    tenant.setName(institutionName.isEmpty() ? "New Institution" : institutionName);
                    tenant.setSlug(slug);
                    tenant.setStatus(Tenant.TenantStatus.ACTIVE);
                    tenant.setInstitutionType(blankToNull(institutionType));
                    tenant.setCity(blankToNull(city));
                    tenant.setState(blankToNull(state));
                    return tenantRepository.saveAndFlush(tenant);
                });
            } catch (DataIntegrityViolationException | org.springframework.transaction.TransactionSystemException e) {
                lastFailure = e;
                // Slug collision — try the next candidate.
            }
        }
        throw lastFailure != null ? lastFailure : new IllegalStateException("Could not allocate tenant slug");
    }

    void issueVerificationToken(User user) {
        LocalDateTime now = nowUtc();
        verificationTokenRepository.invalidateUnusedForUser(user.getId(), now);

        String rawToken = SecureTokens.generate();
        EmailVerificationToken token = new EmailVerificationToken();
        token.setUserId(user.getId());
        token.setTenantId(user.getTenantId());
        token.setTokenHash(SecureTokens.hash(rawToken));
        token.setExpiresAt(now.plus(VERIFICATION_TTL));
        token.setUsedAt(null);
        token.setCreatedAt(now);
        verificationTokenRepository.save(token);

        emailOutboxService.enqueue(user.getTenantId(), user.getEmail(), "verification",
                Map.of(
                        "name", user.getFullName() == null ? "" : user.getFullName(),
                        "actionPath", "/verify-email?token="
                ),
                rawToken);
    }

    private String allocateUsername(String adminName, String email) {
        String base = usernameBase(adminName, email);
        for (int i = 0; i < 50; i++) {
            String candidate = i == 0 ? base : base + "-" + i;
            if (!userRepository.existsByUsername(candidate)) {
                return candidate;
            }
        }
        // Extremely unlikely fallback: random suffix.
        return base + "-" + randomSuffix(4);
    }

    static String usernameBase(String adminName, String email) {
        String source = adminName == null || adminName.isBlank() ? email : adminName;
        String slug = slugify(source, 30);
        if (slug.isEmpty()) {
            slug = "user";
        }
        return slug;
    }

    /** Visible for testing: slug candidates are slugified name + random suffix. */
    static String candidateSlug(String institutionName) {
        String base = slugify(institutionName, 40);
        if (base.isEmpty() || RESERVED_SLUGS.contains(base)) {
            base = "institution";
        }
        return base + "-" + randomSuffix(6);
    }

    static String slugify(String input, int maxLen) {
        if (input == null) {
            return "";
        }
        String normalized = java.text.Normalizer.normalize(input, java.text.Normalizer.Form.NFKD)
                .replaceAll("[^\\p{ASCII}]", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (normalized.length() > maxLen) {
            normalized = normalized.substring(0, maxLen).replaceAll("-+$", "");
        }
        return normalized;
    }

    private static String randomSuffix(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(SLUG_ALPHABET.charAt(RANDOM.nextInt(SLUG_ALPHABET.length())));
        }
        return sb.toString();
    }

    private static String blankToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
