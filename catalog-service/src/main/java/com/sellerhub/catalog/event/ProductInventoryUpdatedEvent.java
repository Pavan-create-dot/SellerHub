package com.sellerhub.catalog.event;

import java.math.BigDecimal;
import java.time.Instant;

public record ProductInventoryUpdatedEvent(
        String eventId,
        String eventType,
        String version,
        Instant occurredAt,
        String productId,
        String sellerId,
        BigDecimal price,
        Integer stockQuantity,
        String updatedBy
) {
}
