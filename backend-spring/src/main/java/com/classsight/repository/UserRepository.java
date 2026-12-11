package com.classsight.repository;

import com.classsight.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import com.classsight.entity.User.Role;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByUsername(String username);
    Optional<User> findByEmail(String email);
    List<User> findByTenantId(Long tenantId);
    List<User> findByTenantIdAndRole(Long tenantId, Role role);
    List<User> findByTenantIdAndRoleIn(Long tenantId, List<Role> roles);
    long countByTenantIdAndRoleIn(Long tenantId, List<Role> roles);
    boolean existsByUsername(String username);
    boolean existsByEmail(String email);
}
