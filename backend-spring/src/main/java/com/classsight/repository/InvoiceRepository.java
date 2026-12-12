package com.classsight.repository;

import com.classsight.entity.Invoice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface InvoiceRepository extends JpaRepository<Invoice, Long> {

    List<Invoice> findByTenantIdOrderByPeriodMonthDesc(Long tenantId);

    Optional<Invoice> findByTenantIdAndPeriodMonthAndPlanKey(Long tenantId, String periodMonth, String planKey);

    List<Invoice> findByStatus(Invoice.Status status);
}
