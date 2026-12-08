package com.classsight.repository.support;

import com.classsight.entity.TenantScopedEntity;
import com.classsight.exception.ResourceNotFoundException;
import com.classsight.security.TenantContext;
import com.classsight.security.TenantGuard;
import jakarta.persistence.EntityManager;
import org.hibernate.Filter;
import org.hibernate.Session;
import org.springframework.data.jpa.repository.support.JpaEntityInformation;
import org.springframework.data.jpa.repository.support.SimpleJpaRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Custom JpaRepository base class that enforces tenant isolation on ID-based lookups
 * (where Hibernate @Filter does not apply to EntityManager.find) and enables
 * the Hibernate tenantFilter for query operations.
 */
public class TenantAwareJpaRepositoryImpl<T, ID> extends SimpleJpaRepository<T, ID> {

    private final EntityManager entityManager;
    private final boolean tenantScoped;

    public TenantAwareJpaRepositoryImpl(JpaEntityInformation<T, ?> entityInformation, EntityManager entityManager) {
        super(entityInformation, entityManager);
        this.entityManager = entityManager;
        this.tenantScoped = TenantScopedEntity.class.isAssignableFrom(entityInformation.getJavaType());
    }

    private void enableTenantFilterIfNeeded() {
        if (!tenantScoped || !TenantContext.isActive()) {
            return;
        }
        Long effectiveTenantId = TenantContext.getEffectiveTenantId();
        Session session = entityManager.unwrap(Session.class);
        Filter filter = session.getEnabledFilter("tenantFilter");
        if (filter == null) {
            session.enableFilter("tenantFilter").setParameter("tenantId", effectiveTenantId);
        } else {
            filter.setParameter("tenantId", effectiveTenantId);
        }
    }

    @Override
    public Optional<T> findById(ID id) {
        enableTenantFilterIfNeeded();
        Optional<T> result = super.findById(id);
        if (tenantScoped && result.isPresent()) {
            TenantScopedEntity scoped = (TenantScopedEntity) result.get();
            if (!TenantGuard.matchesCurrentTenant(scoped.getTenantId())) {
                entityManager.detach(scoped);
                return Optional.empty();
            }
        }
        return result;
    }

    @Override
    public boolean existsById(ID id) {
        return findById(id).isPresent();
    }

    @Override
    public List<T> findAllById(Iterable<ID> ids) {
        enableTenantFilterIfNeeded();
        List<T> all = super.findAllById(ids);
        if (!tenantScoped || !TenantContext.isActive()) {
            return all;
        }
        List<T> filtered = new ArrayList<>();
        for (T item : all) {
            if (TenantGuard.matchesCurrentTenant(((TenantScopedEntity) item).getTenantId())) {
                filtered.add(item);
            } else {
                entityManager.detach(item);
            }
        }
        return filtered;
    }

    @Override
    public void deleteById(ID id) {
        if (!tenantScoped) {
            super.deleteById(id);
            return;
        }
        findById(id).ifPresent(super::delete);
    }

    @Override
    public void delete(T entity) {
        if (tenantScoped && entity instanceof TenantScopedEntity scoped) {
            TenantGuard.requireSameTenant(scoped.getTenantId(), getDomainClass().getSimpleName());
        }
        super.delete(entity);
    }

    @Override
    public <S extends T> S save(S entity) {
        if (tenantScoped && entity instanceof TenantScopedEntity scoped && TenantContext.isActive()) {
            if (scoped.getTenantId() != null && !TenantGuard.matchesCurrentTenant(scoped.getTenantId())) {
                throw new ResourceNotFoundException(getDomainClass().getSimpleName() + " not found");
            }
        }
        return super.save(entity);
    }

    @Override
    public <S extends T> S saveAndFlush(S entity) {
        if (tenantScoped && entity instanceof TenantScopedEntity scoped && TenantContext.isActive()) {
            if (scoped.getTenantId() != null && !TenantGuard.matchesCurrentTenant(scoped.getTenantId())) {
                throw new ResourceNotFoundException(getDomainClass().getSimpleName() + " not found");
            }
        }
        return super.saveAndFlush(entity);
    }
}
