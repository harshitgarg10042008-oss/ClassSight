package com.classsight.security;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class TwoFactorRateLimiter {
    private final long capacity;
    private final Duration window;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public TwoFactorRateLimiter(
            @Value("${auth.rate-limit.totp-capacity:5}") long capacity,
            @Value("${auth.rate-limit.totp-window:10m}") Duration window) {
        this.capacity = Math.max(1, capacity);
        this.window = window == null ? Duration.ofMinutes(10) : window;
    }

    public AuthRateLimiter.RateLimitResult check(String ip, String challengeOrUser) {
        String key = (ip == null ? "unknown" : ip.trim().toLowerCase()) + ":"
                + (challengeOrUser == null ? "unknown" : challengeOrUser.trim().toLowerCase());
        if (buckets.size() > 10_000) buckets.clear();
        Bucket bucket = buckets.computeIfAbsent(key, ignored -> Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(capacity).refillGreedy(capacity, window).build())
                .build());
        var probe = bucket.tryConsumeAndReturnRemaining(1);
        return new AuthRateLimiter.RateLimitResult(probe.isConsumed(),
                probe.isConsumed() ? 0 : Math.max(1, (long) Math.ceil(probe.getNanosToWaitForRefill() / 1_000_000_000.0)));
    }
}
