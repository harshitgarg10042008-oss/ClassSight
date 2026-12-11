package com.classsight.repository;

import com.classsight.entity.JoinRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface JoinRequestRepository extends JpaRepository<JoinRequest, Long> {

    List<JoinRequest> findByTenantIdOrderByCreatedAtDesc(Long tenantId);

    List<JoinRequest> findByTenantIdAndStatusOrderByCreatedAtDesc(Long tenantId, JoinRequest.Status status);

    boolean existsByTenantIdAndEmailAndStatus(Long tenantId, String email, JoinRequest.Status status);

    Optional<JoinRequest> findByTenantIdAndEmailAndStatus(Long tenantId, String email, JoinRequest.Status status);
}
