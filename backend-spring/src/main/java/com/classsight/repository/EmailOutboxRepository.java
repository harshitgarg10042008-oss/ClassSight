package com.classsight.repository;

import com.classsight.entity.EmailOutbox;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface EmailOutboxRepository extends JpaRepository<EmailOutbox, Long> {

    @Query("SELECT e FROM EmailOutbox e WHERE e.status = com.classsight.entity.EmailOutbox.Status.PENDING "
            + "AND (e.nextAttemptAt IS NULL OR e.nextAttemptAt <= :now) ORDER BY e.id ASC")
    List<EmailOutbox> findPending(@Param("now") LocalDateTime now, Pageable pageable);

    long countByStatus(EmailOutbox.Status status);

    @Modifying
    @Query("DELETE FROM EmailOutbox e WHERE e.status = com.classsight.entity.EmailOutbox.Status.SENT AND e.sentAt < :cutoff")
    int deleteSentOlderThan(@Param("cutoff") LocalDateTime cutoff);

    @Modifying
    @Query("DELETE FROM EmailOutbox e WHERE e.status = com.classsight.entity.EmailOutbox.Status.FAILED AND e.createdAt < :cutoff")
    int deleteFailedOlderThan(@Param("cutoff") LocalDateTime cutoff);
}
