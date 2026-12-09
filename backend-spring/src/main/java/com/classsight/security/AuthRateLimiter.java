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
    private final TimeMeter timeMeter;

    private final ConcurrentHashMap<String, Bucket> loginIpBuckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Bucket> loginUserBuckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Bucket> refreshIpBuckets = new ConcurrentHashMap<>();

    @Autowired
    public AuthRateLimiter(
            @Value("${auth.rate-limit.login-ip-capacity:60}") long loginIpCapacity,
            @Value("${auth.rate-limit.login-ip-window:1m}") Duration loginIpWindow,
            @Value("${auth.rate-limit.login-user-capacity:10}") long loginUserCapacity,
            @Value("${auth.rate-limit.login-user-window:1m}") Duration loginUserWindow,
            @Value("${auth.rate-limit.refresh-ip-capacity:60}") long refreshIpCapacity,
            @Value("${auth.rate-limit.refresh-ip-window:1m}") Duration refreshIpWindow,
            Clock clock) {
        this.loginIpCapacity = Math.max(1, loginIpCapacity);
        this.loginIpWindow = loginIpWindow != null ? loginIpWindow : Duration.ofMinutes(1);
        this.loginUserCapacity = Math.max(1, loginUserCapacity);
        this.loginUserWindow = loginUserWindow != null ? loginUserWindow : Duration.ofMinutes(1);
        this.refreshIpCapacity = Math.max(1, refreshIpCapacity);
        this.refreshIpWindow = refreshIpWindow != null ? refreshIpWindow : Duration.ofMinutes(1);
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
