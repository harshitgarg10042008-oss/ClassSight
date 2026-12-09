package com.classsight.service;

import com.classsight.entity.AuthEvent;
import com.classsight.repository.AuthEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Service
public class AuthEventService {

    private final AuthEventRepository authEventRepository;
    private final Clock clock;

    public AuthEventService(AuthEventRepository authEventRepository, Clock clock) {
        this.authEventRepository = authEventRepository;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordInNewTx(
            Long tenantId,
            Long userId,
            String usernameAttempted,
            AuthEvent.EventType type,
            String ip,
            String userAgent) {
        saveEvent(tenantId, userId, usernameAttempted, type, ip, userAgent);
    }

    public void record(
            Long tenantId,
            Long userId,
            String usernameAttempted,
            AuthEvent.EventType type,
            String ip,
            String userAgent) {
        saveEvent(tenantId, userId, usernameAttempted, type, ip, userAgent);
    }

    private void saveEvent(
            Long tenantId,
            Long userId,
            String usernameAttempted,
            AuthEvent.EventType type,
            String ip,
            String userAgent) {
        AuthEvent event = new AuthEvent();
        event.setTenantId(tenantId);
        event.setUserId(userId);
        event.setUsernameAttempted(truncate(usernameAttempted, 255));
        event.setType(type);
        event.setIp(truncate(ip, 64));
        event.setUserAgent(truncate(userAgent, 512));
        event.setCreatedAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        authEventRepository.save(event);
    }

    private static String truncate(String val, int maxLen) {
        if (val == null) {
            return null;
        }
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }
}
