package com.classsight.repository.support;

import com.classsight.entity.TenantScopedEntity;
import com.classsight.security.TenantContext;
import jakarta.persistence.EntityManager;
import org.aopalliance.intercept.MethodInterceptor;
import org.hibernate.Filter;
import org.hibernate.Session;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactoryBean;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.core.support.RepositoryFactorySupport;

/**
 * Ensures Hibernate's tenantFilter is enabled on the EntityManager before any derived
 * or @Query repository method executes on a TenantScopedEntity repository.
 */
public class TenantJpaRepositoryFactoryBean<R extends Repository<T, ID>, T, ID>
        extends JpaRepositoryFactoryBean<R, T, ID> {

    public TenantJpaRepositoryFactoryBean(Class<? extends R> repositoryInterface) {
        super(repositoryInterface);
    }

    @Override
    protected RepositoryFactorySupport createRepositoryFactory(EntityManager entityManager) {
        JpaRepositoryFactory factory = new JpaRepositoryFactory(entityManager);
        factory.setRepositoryBaseClass(TenantAwareJpaRepositoryImpl.class);
        factory.addRepositoryProxyPostProcessor((proxyFactory, repositoryInformation) -> {
            if (TenantScopedEntity.class.isAssignableFrom(repositoryInformation.getDomainType())) {
                proxyFactory.addAdvice((MethodInterceptor) invocation -> {
                    if (TenantContext.isActive()) {
                        Session session = entityManager.unwrap(Session.class);
                        Long effectiveTenantId = TenantContext.getEffectiveTenantId();
                        Filter filter = session.getEnabledFilter("tenantFilter");
                        if (filter == null) {
                            session.enableFilter("tenantFilter").setParameter("tenantId", effectiveTenantId);
                        } else {
                            filter.setParameter("tenantId", effectiveTenantId);
                        }
                    }
                    return invocation.proceed();
                });
            }
        });
        return factory;
    }
}
