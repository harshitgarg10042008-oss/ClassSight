package com.classsight.repository;

import com.classsight.entity.AuthEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AuthEventRepository extends JpaRepository<AuthEvent, Long> {
    List<AuthEvent> findTop100ByTenantIdOrderByCreatedAtDesc(Long tenantId);

    List<AuthEvent> findTop20ByUserIdAndTypeOrderByCreatedAtDesc(Long userId, AuthEvent.EventType type);

    @Query("""
            SELECT count(e) FROM AuthEvent e
            WHERE e.type = com.classsight.entity.AuthEvent$EventType.LOGIN_FAIL
              AND (e.userId = :userId
                   OR (:username IS NOT NULL AND lower(e.usernameAttempted) = lower(:username))
                   OR (:email IS NOT NULL AND lower(e.usernameAttempted) = lower(:email)))
            """)
    long countFailedLoginsForUser(
            @Param("userId") Long userId,
            @Param("username") String username,
            @Param("email") String email);
}
