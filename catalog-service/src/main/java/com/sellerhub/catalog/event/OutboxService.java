package com.sellerhub.catalog.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sellerhub.catalog.entity.OutboxEvent;
import com.sellerhub.catalog.entity.OutboxStatus;
import com.sellerhub.catalog.repository.OutboxEventRepository;
import org.springframework.stereotype.Service;

@Service
public class OutboxService {

    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    public OutboxService(OutboxEventRepository outboxEventRepository, ObjectMapper objectMapper) {
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
    }

    public OutboxEvent saveEvent(String eventId, String topic, String partitionKey, String eventType, Object payload) {
        OutboxEvent event = new OutboxEvent();
        event.setEventId(eventId);
        event.setTopic(topic);
        event.setPartitionKey(partitionKey);
        event.setEventType(eventType);
        event.setPayload(serialize(payload));
        event.setStatus(OutboxStatus.PENDING);
        event.setRetryCount(0);
        return outboxEventRepository.save(event);
    }

    private String serialize(Object payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize outbox event payload", ex);
        }
    }
}
