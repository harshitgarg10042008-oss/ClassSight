package com.classsight.config;

import com.classsight.entity.EmailOutbox;
import com.classsight.repository.EmailOutboxRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OperationalMetricsConfiguration {

    @Bean
    MeterBinder emailOutboxMetrics(EmailOutboxRepository repository) {
        return registry -> Gauge.builder("classsight.email.outbox.pending", repository,
                        outbox -> outbox.countByStatus(EmailOutbox.Status.PENDING))
                .description("Number of pending email outbox rows")
                .register(registry);
    }
}
