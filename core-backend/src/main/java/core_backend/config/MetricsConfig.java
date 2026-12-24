package core_backend.config;

import core_backend.entity.DocumentStatus;
import core_backend.outbox.OutboxEventRepository;
import core_backend.repository.KycDocumentRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Backlog gauges. Queue and DLQ depth come from RabbitMQ itself. */
@Configuration
public class MetricsConfig {

    @Bean
    public MeterBinder backlogMetrics(OutboxEventRepository outbox, KycDocumentRepository documents) {
        return registry -> {
            Gauge.builder("kyc.outbox.unsent", outbox::countBySentAtIsNull).register(registry);
            for (DocumentStatus status : new DocumentStatus[]{
                    DocumentStatus.PENDING, DocumentStatus.PROCESSING, DocumentStatus.MANUAL_REVIEW}) {
                Gauge.builder("kyc.documents.open", () -> documents.countByStatus(status))
                        .tag("status", status.name()).register(registry);
            }
        };
    }
}
