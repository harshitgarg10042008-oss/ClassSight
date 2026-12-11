package com.classsight.security;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeMeter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class AuthRateLimiter {

    public record RateLimitResult(boolean allowed, long retryAfterSeconds) {}

    private static final int MAX_BUCKETS = 10_000;

    private final long loginIpCapacity;
    private final Duration loginIpWindow;
    private final long loginUserCapacity;
    private final Duration loginUserWindow;
    private final long refreshIpCapacity;
    private final Duration refreshIpWindow;

    private final long signupIpCapacity;
    private final Duration signupIpWindow;
    private final long signupEmailCapacity;
    private final Duration signupEmailWindow;
    private final long resetIpCapacity;
    private final Duration resetIpWindow;
    private final long resetEmailCapacity;
    private final Duration resetEmailWindow;
    private final long resendIpCapacity;
    private final Duration resendIpWindow;
    private final long resendEmailCapacity;
    private final Duration resendEmailWindow;
    private final long joinIpCapacity;
    private final Duration joinIpWindow;
    private final long joinEmailCapacity;
    private final Duration joinEmailWindow;

    private final TimeMeter timeMeter;

    private final ConcurrentHashMap<String, Bucket> loginIpBuckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Bucket> loginUserBuckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Bucket> refreshIpBuckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Bucket> signupIpBuckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Bucket> signupEmailBuckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Bucket> resetIpBuckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Bucket> resetEmailBuckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Bucket> resendIpBuckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Bucket> resendEmailBuckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Bucket> joinIpBuckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Bucket> joinEmailBuckets = new ConcurrentHashMap<>();

    /**
     * Backward-compatible constructor used by existing unit tests; applies the documented defaults.
     */
    public AuthRateLimiter(
            long loginIpCapacity,
            Duration loginIpWindow,
            long loginUserCapacity,
            Duration loginUserWindow,
            long refreshIpCapacity,
            Duration refreshIpWindow,
            Clock clock) {
        this(loginIpCapacity, loginIpWindow, loginUserCapacity, loginUserWindow,
                refreshIpCapacity, refreshIpWindow,
                5, Duration.ofHours(1), 3, Duration.ofHours(1),
                5, Duration.ofHours(1), 3, Duration.ofHours(1),
                10, Duration.ofHours(1), 3, Duration.ofHours(1),
                10, Duration.ofHours(1), 5, Duration.ofHours(1),
                clock);
    }

    @Autowired
    public AuthRateLimiter(
            @Value("${auth.rate-limit.login-ip-capacity:60}") long loginIpCapacity,
            @Value("${auth.rate-limit.login-ip-window:1m}") Duration loginIpWindow,
            @Value("${auth.rate-limit.login-user-capacity:10}") long loginUserCapacity,
            @Value("${auth.rate-limit.login-user-window:1m}") Duration loginUserWindow,
            @Value("${auth.rate-limit.refresh-ip-capacity:60}") long refreshIpCapacity,
            @Value("${auth.rate-limit.refresh-ip-window:1m}") Duration refreshIpWindow,
            @Value("${auth.rate-limit.signup-ip-capacity:5}") long signupIpCapacity,
            @Value("${auth.rate-limit.signup-ip-window:1h}") Duration signupIpWindow,
            @Value("${auth.rate-limit.signup-email-capacity:3}") long signupEmailCapacity,
            @Value("${auth.rate-limit.signup-email-window:1h}") Duration signupEmailWindow,
            @Value("${auth.rate-limit.reset-ip-capacity:5}") long resetIpCapacity,
            @Value("${auth.rate-limit.reset-ip-window:1h}") Duration resetIpWindow,
            @Value("${auth.rate-limit.reset-email-capacity:3}") long resetEmailCapacity,
            @Value("${auth.rate-limit.reset-email-window:1h}") Duration resetEmailWindow,
            @Value("${auth.rate-limit.resend-ip-capacity:10}") long resendIpCapacity,
            @Value("${auth.rate-limit.resend-ip-window:1h}") Duration resendIpWindow,
            @Value("${auth.rate-limit.resend-email-capacity:3}") long resendEmailCapacity,
            @Value("${auth.rate-limit.resend-email-window:1h}") Duration resendEmailWindow,
            @Value("${auth.rate-limit.join-ip-capacity:10}") long joinIpCapacity,
            @Value("${auth.rate-limit.join-ip-window:1h}") Duration joinIpWindow,
            @Value("${auth.rate-limit.join-email-capacity:5}") long joinEmailCapacity,
            @Value("${auth.rate-limit.join-email-window:1h}") Duration joinEmailWindow,
            Clock clock) {
        this.loginIpCapacity = Math.max(1, loginIpCapacity);
        this.loginIpWindow = loginIpWindow != null ? loginIpWindow : Duration.ofMinutes(1);
        this.loginUserCapacity = Math.max(1, loginUserCapacity);
        this.loginUserWindow = loginUserWindow != null ? loginUserWindow : Duration.ofMinutes(1);
        this.refreshIpCapacity = Math.max(1, refreshIpCapacity);
        this.refreshIpWindow = refreshIpWindow != null ? refreshIpWindow : Duration.ofMinutes(1);
        this.signupIpCapacity = Math.max(1, signupIpCapacity);
        this.signupIpWindow = signupIpWindow != null ? signupIpWindow : Duration.ofHours(1);
        this.signupEmailCapacity = Math.max(1, signupEmailCapacity);
        this.signupEmailWindow = signupEmailWindow != null ? signupEmailWindow : Duration.ofHours(1);
        this.resetIpCapacity = Math.max(1, resetIpCapacity);
        this.resetIpWindow = resetIpWindow != null ? resetIpWindow : Duration.ofHours(1);
        this.resetEmailCapacity = Math.max(1, resetEmailCapacity);
        this.resetEmailWindow = resetEmailWindow != null ? resetEmailWindow : Duration.ofHours(1);
        this.resendIpCapacity = Math.max(1, resendIpCapacity);
        this.resendIpWindow = resendIpWindow != null ? resendIpWindow : Duration.ofHours(1);
        this.resendEmailCapacity = Math.max(1, resendEmailCapacity);
        this.resendEmailWindow = resendEmailWindow != null ? resendEmailWindow : Duration.ofHours(1);
        this.joinIpCapacity = Math.max(1, joinIpCapacity);
        this.joinIpWindow = joinIpWindow != null ? joinIpWindow : Duration.ofHours(1);
        this.joinEmailCapacity = Math.max(1, joinEmailCapacity);
        this.joinEmailWindow = joinEmailWindow != null ? joinEmailWindow : Duration.ofHours(1);
        Clock effectiveClock = clock != null ? clock : Clock.systemUTC();
        this.timeMeter = new TimeMeter() {
            @Override
            public long currentTimeNanos() {
                Instant now = effectiveClock.instant();
                return now.getEpochSecond() * 1_000_000_000L + now.getNano();
            }

            @Override
            public boolean isWallClockBased() {
                return false;
            }
        };
    }

    public RateLimitResult checkLogin(String ip, String usernameOrEmail) {
        String ipKey = normalizeKey(ip);
        Bucket ipBucket = getOrCreate(loginIpBuckets, ipKey, loginIpCapacity, loginIpWindow);
        ConsumptionProbe ipProbe = ipBucket.tryConsumeAndReturnRemaining(1);
        if (!ipProbe.isConsumed()) {
            return new RateLimitResult(false, toRetryAfterSeconds(ipProbe.getNanosToWaitForRefill()));
        }

        if (usernameOrEmail != null && !usernameOrEmail.isBlank()) {
            String userKey = normalizeKey(usernameOrEmail);
            Bucket userBucket = getOrCreate(loginUserBuckets, userKey, loginUserCapacity, loginUserWindow);
            ConsumptionProbe userProbe = userBucket.tryConsumeAndReturnRemaining(1);
            if (!userProbe.isConsumed()) {
                return new RateLimitResult(false, toRetryAfterSeconds(userProbe.getNanosToWaitForRefill()));
            }
        }

        return new RateLimitResult(true, 0);
    }

    public RateLimitResult checkRefresh(String ip) {
        String ipKey = normalizeKey(ip);
        Bucket ipBucket = getOrCreate(refreshIpBuckets, ipKey, refreshIpCapacity, refreshIpWindow);
        ConsumptionProbe probe = ipBucket.tryConsumeAndReturnRemaining(1);
        if (!probe.isConsumed()) {
            return new RateLimitResult(false, toRetryAfterSeconds(probe.getNanosToWaitForRefill()));
        }
        return new RateLimitResult(true, 0);
    }

    public RateLimitResult checkSignup(String ip, String email) {
        return checkPair(signupIpBuckets, signupIpCapacity, signupIpWindow,
                signupEmailBuckets, signupEmailCapacity, signupEmailWindow, ip, email);
    }

    public RateLimitResult checkPasswordReset(String ip, String email) {
        return checkPair(resetIpBuckets, resetIpCapacity, resetIpWindow,
                resetEmailBuckets, resetEmailCapacity, resetEmailWindow, ip, email);
    }

    public RateLimitResult checkResendVerification(String ip, String email) {
        return checkPair(resendIpBuckets, resendIpCapacity, resendIpWindow,
                resendEmailBuckets, resendEmailCapacity, resendEmailWindow, ip, email);
    }

    public RateLimitResult checkJoinRequest(String ip, String email) {
        return checkPair(joinIpBuckets, joinIpCapacity, joinIpWindow,
                joinEmailBuckets, joinEmailCapacity, joinEmailWindow, ip, email);
    }

    private RateLimitResult checkPair(
            ConcurrentHashMap<String, Bucket> ipMap, long ipCapacity, Duration ipWindow,
            ConcurrentHashMap<String, Bucket> emailMap, long emailCapacity, Duration emailWindow,
            String ip, String email) {
        String ipKey = normalizeKey(ip);
        Bucket ipBucket = getOrCreate(ipMap, ipKey, ipCapacity, ipWindow);
        ConsumptionProbe ipProbe = ipBucket.tryConsumeAndReturnRemaining(1);
        if (!ipProbe.isConsumed()) {
            return new RateLimitResult(false, toRetryAfterSeconds(ipProbe.getNanosToWaitForRefill()));
        }

        if (email != null && !email.isBlank()) {
            String emailKey = normalizeKey(email);
            Bucket emailBucket = getOrCreate(emailMap, emailKey, emailCapacity, emailWindow);
            ConsumptionProbe emailProbe = emailBucket.tryConsumeAndReturnRemaining(1);
            if (!emailProbe.isConsumed()) {
                return new RateLimitResult(false, toRetryAfterSeconds(emailProbe.getNanosToWaitForRefill()));
            }
        }

        return new RateLimitResult(true, 0);
    }

    private Bucket getOrCreate(ConcurrentHashMap<String, Bucket> map, String key, long capacity, Duration window) {
        if (map.size() > MAX_BUCKETS) {
            map.clear();
        }
        return map.computeIfAbsent(key, k -> Bucket.builder()
                .withCustomTimePrecision(timeMeter)
                .addLimit(Bandwidth.builder()
                        .capacity(capacity)
                        .refillGreedy(capacity, window)
                        .build())
                .build());
    }

    private static long toRetryAfterSeconds(long nanos) {
        if (nanos <= 0) {
            return 1L;
        }
        return Math.max(1L, (long) Math.ceil(nanos / 1_000_000_000.0));
    }

    private static String normalizeKey(String value) {
        if (value == null || value.isBlank()) {
            return "unknown";
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }
}
