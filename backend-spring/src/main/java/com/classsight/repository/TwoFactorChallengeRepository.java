package com.classsight.repository;

import com.classsight.entity.TwoFactorChallenge;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;

public interface TwoFactorChallengeRepository extends JpaRepository<TwoFactorChallenge, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from TwoFactorChallenge c where c.tokenHash = :tokenHash")
    Optional<TwoFactorChallenge> lockByTokenHash(@Param("tokenHash") String tokenHash);

    long deleteByUserIdAndExpiresAtBefore(Long userId, LocalDateTime cutoff);
}
