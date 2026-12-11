package com.classsight.repository;

import com.classsight.entity.UserTotp;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserTotpRepository extends JpaRepository<UserTotp, Long> {
    Optional<UserTotp> findByUserId(Long userId);
    boolean existsByUserIdAndEnabledTrue(Long userId);
    void deleteByUserId(Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from UserTotp t where t.userId = :userId")
    Optional<UserTotp> lockByUserId(@Param("userId") Long userId);
}
