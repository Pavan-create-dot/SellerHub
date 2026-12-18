package com.sellerhub.catalog.event;

import com.sellerhub.catalog.entity.OutboxEvent;
import com.sellerhub.catalog.entity.OutboxStatus;
import com.sellerhub.catalog.repository.OutboxEventRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(name = "outbox.publisher.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private static final int MAX_RETRIES = 5;

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final Counter outboxSentCounter;
    private final Counter outboxFailedCounter;

    public OutboxPublisher(
            OutboxEventRepository outboxEventRepository,
            KafkaTemplate<String, String> kafkaTemplate,
            MeterRegistry meterRegistry
    ) {
        this.outboxEventRepository = outboxEventRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.outboxSentCounter = Counter.builder("sellerhub.outbox.events.sent")
                .description("Number of outbox events published to Kafka")
                .register(meterRegistry);
        this.outboxFailedCounter = Counter.builder("sellerhub.outbox.events.failed")
                .description("Number of outbox event publish failures")
                .register(meterRegistry);
    }

    @Scheduled(fixedDelayString = "${outbox.poll-interval-ms:2000}")
    public void publishPendingEvents() {
        List<OutboxEvent> pending = outboxEventRepository.findTop50ByStatusOrderByCreatedAtAsc(OutboxStatus.PENDING);
        for (OutboxEvent event : pending) {
            publishSingle(event);
        }
    }

    public void publishSingle(OutboxEvent event) {
        try {
            kafkaTemplate.send(event.getTopic(), event.getPartitionKey(), event.getPayload())
                    .get(5, TimeUnit.SECONDS);
            event.setStatus(OutboxStatus.SENT);
            event.setSentAt(Instant.now());
            outboxEventRepository.save(event);
            outboxSentCounter.increment();
        } catch (Exception ex) {
            int nextRetries = event.getRetryCount() + 1;
            event.setRetryCount(nextRetries);
            if (nextRetries >= MAX_RETRIES) {
                event.setStatus(OutboxStatus.FAILED);
            }
            outboxEventRepository.save(event);
            outboxFailedCounter.increment();
            log.warn("Failed to publish outbox event {} (attempt {}): {}",
                    event.getEventId(), nextRetries, ex.getMessage());
        }
    }
}
