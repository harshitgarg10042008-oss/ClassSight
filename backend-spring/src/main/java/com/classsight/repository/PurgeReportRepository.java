package com.classsight.repository;

import com.classsight.entity.PurgeReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PurgeReportRepository extends JpaRepository<PurgeReport, Long> {
    List<PurgeReport> findByTenantIdOrderByRanAtDesc(Long tenantId);
}
