package com.sellerhub.catalog.event;

import java.time.Instant;

public record SellerApprovedEvent(
        String eventId,
        String eventType,
        String version,
        Instant occurredAt,
        String sellerId,
        String userId,
        String businessName,
        String contactEmail,
        String approvedBy
) {
}
