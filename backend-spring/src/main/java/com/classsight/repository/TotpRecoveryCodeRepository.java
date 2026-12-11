package com.classsight.repository;

import com.classsight.entity.TotpRecoveryCode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TotpRecoveryCodeRepository extends JpaRepository<TotpRecoveryCode, Long> {
    List<TotpRecoveryCode> findByUserIdAndUsedAtIsNull(Long userId);
    Optional<TotpRecoveryCode> findByUserIdAndTokenHashAndUsedAtIsNull(Long userId, String tokenHash);
    void deleteByUserId(Long userId);
    @Modifying
    @Query("update TotpRecoveryCode c set c.usedAt = :usedAt where c.id = :id and c.usedAt is null")
    int markUsed(@Param("id") Long id, @Param("usedAt") LocalDateTime usedAt);
}
