package com.classsight.security;

import com.classsight.entity.Tenant;
import com.classsight.entity.User;
import com.classsight.repository.TenantRepository;
import com.classsight.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class UserDetailsServiceImpl implements UserDetailsService {

    @Autowired
    private UserRepository userRepository;

    @Autowired(required = false)
    private TenantRepository tenantRepository;

    @Override
    public UserDetails loadUserByUsername(String usernameOrEmail) throws UsernameNotFoundException {
        User user = userRepository.findByUsername(usernameOrEmail)
                .orElseGet(() -> userRepository.findByEmail(usernameOrEmail)
                        .orElseThrow(() -> new UsernameNotFoundException("User not found with username or email: " + usernameOrEmail)));

        // Soft-deleted users are invisible via @SQLRestriction; also refuse
        // users whose institution is in the trash (tenant row hidden the same way).
        if (user.getDeletedAt() != null) {
            throw new UsernameNotFoundException("User not found");
        }
        if (user.getTenantId() != null && tenantRepository != null) {
            Tenant tenant = tenantRepository.findById(user.getTenantId()).orElse(null);
            if (tenant == null || tenant.getDeletedAt() != null) {
                throw new UsernameNotFoundException("User not found");
            }
        }

        return org.springframework.security.core.userdetails.User.builder()
                .username(user.getUsername())
                .password(user.getPassword())
                .disabled(!Boolean.TRUE.equals(user.getEnabled()))
                .roles(user.getRole().name())
                .build();
    }
}
