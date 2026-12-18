package com.sellerhub.notification.event

import java.math.BigDecimal
import java.time.Instant

data class SellerApprovedEvent(
    val eventId: String,
    val eventType: String,
    val version: String,
    val occurredAt: Instant,
    val sellerId: String,
    val userId: String,
    val businessName: String,
    val contactEmail: String,
    val approvedBy: String
)

data class ProductStatusChangedEvent(
    val eventId: String,
    val eventType: String,
    val version: String,
    val occurredAt: Instant,
    val productId: String,
    val sellerId: String,
    val productName: String,
    val previousStatus: String,
    val newStatus: String,
    val changedBy: String,
    val reason: String? = null
)

data class ProductInventoryUpdatedEvent(
    val eventId: String,
    val eventType: String,
    val version: String,
    val occurredAt: Instant,
    val productId: String,
    val sellerId: String,
    val price: BigDecimal,
    val stockQuantity: Int,
    val updatedBy: String
)
