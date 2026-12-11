package com.classsight.repository;

import com.classsight.entity.Invite;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface InviteRepository extends JpaRepository<Invite, Long> {

    Optional<Invite> findByTokenHash(String tokenHash);

    List<Invite> findByTenantIdOrderByCreatedAtDesc(Long tenantId);

    List<Invite> findByTenantIdAndEmailAndStatus(Long tenantId, String email, Invite.Status status);

    Optional<Invite> findByTenantIdAndEmailAndStatusOrderByCreatedAtDesc(Long tenantId, String email, Invite.Status status);
}
