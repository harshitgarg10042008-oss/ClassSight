package com.classsight.repository;

import com.classsight.entity.OnDutyEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface OnDutyEventRepository extends JpaRepository<OnDutyEvent, Long> {

    List<OnDutyEvent> findByTenantIdAndEventDateAndRemovedAtIsNullOrderByCreatedAtDesc(Long tenantId, LocalDate eventDate);

    List<OnDutyEvent> findByTenantIdAndRemovedAtIsNullOrderByEventDateDesc(Long tenantId);
}
