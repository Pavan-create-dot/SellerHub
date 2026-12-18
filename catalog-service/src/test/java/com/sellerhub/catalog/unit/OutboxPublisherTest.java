package com.sellerhub.catalog.unit;

import com.sellerhub.catalog.entity.OutboxEvent;
import com.sellerhub.catalog.entity.OutboxStatus;
import com.sellerhub.catalog.event.OutboxPublisher;
import com.sellerhub.catalog.repository.OutboxEventRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxPublisherTest {

    @Mock
    private OutboxEventRepository outboxEventRepository;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    private SimpleMeterRegistry meterRegistry;
    private OutboxPublisher outboxPublisher;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        outboxPublisher = new OutboxPublisher(outboxEventRepository, kafkaTemplate, meterRegistry);
    }

    @Test
    void publishPendingEvents_onSuccess_marksEventSent() {
        OutboxEvent event = new OutboxEvent();
        event.setEventId("evt-1");
        event.setTopic("seller.events");
        event.setPartitionKey("seller-1");
        event.setPayload("{\"eventId\":\"evt-1\"}");
        event.setStatus(OutboxStatus.PENDING);
        event.setRetryCount(0);

        CompletableFuture<SendResult<String, String>> future = CompletableFuture.completedFuture(null);
        when(outboxEventRepository.findTop50ByStatusOrderByCreatedAtAsc(OutboxStatus.PENDING))
                .thenReturn(List.of(event));
        when(kafkaTemplate.send("seller.events", "seller-1", "{\"eventId\":\"evt-1\"}"))
                .thenReturn(future);

        outboxPublisher.publishPendingEvents();

        assertEquals(OutboxStatus.SENT, event.getStatus());
        assertNotNull(event.getSentAt());
        assertEquals(1.0, meterRegistry.counter("sellerhub.outbox.events.sent").count());
        verify(outboxEventRepository).save(event);
    }

    @Test
    void publishPendingEvents_onFailure_incrementsRetryCountAndMarksFailedAtMax() {
        OutboxEvent event = new OutboxEvent();
        event.setEventId("evt-2");
        event.setTopic("product.events");
        event.setPartitionKey("prod-1");
        event.setPayload("{\"eventId\":\"evt-2\"}");
        event.setStatus(OutboxStatus.PENDING);
        event.setRetryCount(4);

        CompletableFuture<SendResult<String, String>> failed = new CompletableFuture<>();
        failed.completeExceptionally(new RuntimeException("Kafka unavailable"));
        when(outboxEventRepository.findTop50ByStatusOrderByCreatedAtAsc(OutboxStatus.PENDING))
                .thenReturn(List.of(event));
        when(kafkaTemplate.send("product.events", "prod-1", "{\"eventId\":\"evt-2\"}"))
                .thenReturn(failed);

        outboxPublisher.publishPendingEvents();

        assertEquals(5, event.getRetryCount());
        assertEquals(OutboxStatus.FAILED, event.getStatus());
        assertEquals(1.0, meterRegistry.counter("sellerhub.outbox.events.failed").count());
        verify(outboxEventRepository).save(event);
    }
}
