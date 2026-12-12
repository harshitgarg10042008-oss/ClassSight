package com.classsight.repository;

import com.classsight.entity.OnDutySelection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface OnDutySelectionRepository extends JpaRepository<OnDutySelection, Long> {

    List<OnDutySelection> findByEventIdAndRemovedAtIsNull(Long eventId);

    List<OnDutySelection> findByTenantIdAndEventIdAndRemovedAtIsNull(Long tenantId, Long eventId);

    boolean existsByTenantIdAndEventIdAndStudent_IdAndRemovedAtIsNull(Long tenantId, Long eventId, Long studentId);

    long countByTenantIdAndEventIdAndTeacher_IdAndRemovedAtIsNull(Long tenantId, Long eventId, Long teacherId);

    @Query("""
        SELECT s FROM OnDutySelection s
        JOIN OnDutyEvent e ON e.id = s.eventId
        WHERE s.tenantId = :tenantId AND s.student.id = :studentId
          AND s.removedAt IS NULL AND e.removedAt IS NULL AND e.eventDate = :date
        """)
    List<OnDutySelection> findActiveForStudentOnDate(@Param("tenantId") Long tenantId,
                                                     @Param("studentId") Long studentId,
                                                     @Param("date") LocalDate date);
}
