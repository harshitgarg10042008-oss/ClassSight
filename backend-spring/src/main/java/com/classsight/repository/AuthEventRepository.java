package com.classsight.repository;

import com.classsight.entity.AuthEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AuthEventRepository extends JpaRepository<AuthEvent, Long> {
    List<AuthEvent> findTop100ByTenantIdOrderByCreatedAtDesc(Long tenantId);
}
