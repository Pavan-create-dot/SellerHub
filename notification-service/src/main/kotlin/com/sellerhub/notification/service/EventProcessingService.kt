package com.sellerhub.notification.service

import com.sellerhub.notification.entity.AuditLog
import com.sellerhub.notification.entity.Notification
import com.sellerhub.notification.event.ProductInventoryUpdatedEvent
import com.sellerhub.notification.event.ProductStatusChangedEvent
import com.sellerhub.notification.event.SellerApprovedEvent
import com.sellerhub.notification.repository.AuditLogRepository
import com.sellerhub.notification.repository.NotificationRepository
import org.slf4j.LoggerFactory
import org.springframework.dao.DuplicateKeyException
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service

@Component
class AuditLogWriter(private val auditLogRepository: AuditLogRepository) {
    fun save(auditLog: AuditLog): AuditLog = auditLogRepository.save(auditLog)
}

@Service
class EventProcessingService(
    private val notificationRepository: NotificationRepository,
    private val auditLogWriter: AuditLogWriter
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun processSellerApproved(event: SellerApprovedEvent) {
        val notification = Notification(
            eventId = event.eventId,
            eventType = event.eventType,
            recipientId = event.sellerId,
            recipientEmail = event.contactEmail,
            subject = "Seller Account Approved",
            message = "Your seller account '${event.businessName}' has been approved."
        )
        val auditLog = AuditLog(
            eventId = event.eventId,
            eventType = event.eventType,
            entityType = "SELLER",
            entityId = event.sellerId,
            actorId = event.approvedBy,
            details = mapOf(
                "userId" to event.userId,
                "businessName" to event.businessName,
                "contactEmail" to event.contactEmail
            ),
            occurredAt = event.occurredAt
        )
        persistBoth(event.eventId, notification, auditLog)
    }

    fun processProductStatusChanged(event: ProductStatusChangedEvent) {
        val notification = Notification(
            eventId = event.eventId,
            eventType = event.eventType,
            recipientId = event.sellerId,
            subject = "Product Status Updated: ${event.newStatus}",
            message = "Product '${event.productName}' changed from ${event.previousStatus} to ${event.newStatus}."
        )
        val auditLog = AuditLog(
            eventId = event.eventId,
            eventType = event.eventType,
            entityType = "PRODUCT",
            entityId = event.productId,
            actorId = event.changedBy,
            details = mapOf(
                "sellerId" to event.sellerId,
                "productName" to event.productName,
                "previousStatus" to event.previousStatus,
                "newStatus" to event.newStatus,
                "reason" to event.reason
            ),
            occurredAt = event.occurredAt
        )
        persistBoth(event.eventId, notification, auditLog)
    }

    fun processProductInventoryUpdated(event: ProductInventoryUpdatedEvent) {
        val notification = Notification(
            eventId = event.eventId,
            eventType = event.eventType,
            recipientId = event.sellerId,
            subject = "Product Inventory Updated",
            message = "Product ${event.productId} updated: price=${event.price}, stock=${event.stockQuantity}."
        )
        val auditLog = AuditLog(
            eventId = event.eventId,
            eventType = event.eventType,
            entityType = "PRODUCT",
            entityId = event.productId,
            actorId = event.updatedBy,
            details = mapOf(
                "sellerId" to event.sellerId,
                "price" to event.price.toString(),
                "stockQuantity" to event.stockQuantity
            ),
            occurredAt = event.occurredAt
        )
        persistBoth(event.eventId, notification, auditLog)
    }

    private fun persistBoth(eventId: String, notification: Notification, auditLog: AuditLog) {
        saveIdempotently("notifications", eventId) { notificationRepository.save(notification) }
        saveIdempotently("audit_logs", eventId) { auditLogWriter.save(auditLog) }
    }

    private fun saveIdempotently(collection: String, eventId: String, saveBlock: () -> Unit) {
        try {
            saveBlock()
        } catch (ex: DuplicateKeyException) {
            log.info("Skipping duplicate eventId {} in {}", eventId, collection)
        }
    }
}
