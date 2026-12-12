package com.classsight.repository;

import com.classsight.entity.StudentImportBatch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface StudentImportBatchRepository extends JpaRepository<StudentImportBatch, Long> {

    List<StudentImportBatch> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
}
