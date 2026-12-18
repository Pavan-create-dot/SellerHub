package com.sellerhub.catalog.event;

import java.time.Instant;

public record ProductStatusChangedEvent(
        String eventId,
        String eventType,
        String version,
        Instant occurredAt,
        String productId,
        String sellerId,
        String productName,
        String previousStatus,
        String newStatus,
        String changedBy,
        String reason
) {
}
