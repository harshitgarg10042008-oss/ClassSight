package com.classsight.repository;

import com.classsight.entity.OnDutyTeacherQuota;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OnDutyTeacherQuotaRepository extends JpaRepository<OnDutyTeacherQuota, OnDutyTeacherQuota.Pk> {

    List<OnDutyTeacherQuota> findByEventId(Long eventId);

    Optional<OnDutyTeacherQuota> findByEventIdAndTeacherId(Long eventId, Long teacherId);

    void deleteByEventId(Long eventId);
}
