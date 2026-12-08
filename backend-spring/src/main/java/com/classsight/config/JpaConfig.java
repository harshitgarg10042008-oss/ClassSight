package com.classsight.config;

import com.classsight.repository.support.TenantAwareJpaRepositoryImpl;
import com.classsight.repository.support.TenantJpaRepositoryFactoryBean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@Configuration
@EnableJpaRepositories(
        basePackages = "com.classsight.repository",
        repositoryBaseClass = TenantAwareJpaRepositoryImpl.class,
        repositoryFactoryBeanClass = TenantJpaRepositoryFactoryBean.class
)
public class JpaConfig {
}
