package com.sellerhub.notification.consumer

import com.fasterxml.jackson.databind.ObjectMapper
import com.sellerhub.notification.event.ProductInventoryUpdatedEvent
import com.sellerhub.notification.event.ProductStatusChangedEvent
import com.sellerhub.notification.event.SellerApprovedEvent
import com.sellerhub.notification.service.EventProcessingService
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.stereotype.Component

@Component
class CatalogEventConsumer(
    private val objectMapper: ObjectMapper,
    private val eventProcessingService: EventProcessingService
) {

    @KafkaListener(topics = ["seller.events"], groupId = "\${spring.kafka.consumer.group-id}")
    fun onSellerEvent(payload: String) {
        val event = objectMapper.readValue(payload, SellerApprovedEvent::class.java)
        eventProcessingService.processSellerApproved(event)
    }

    @KafkaListener(topics = ["product.events"], groupId = "\${spring.kafka.consumer.group-id}")
    fun onProductEvent(payload: String) {
        val root = objectMapper.readTree(payload)
        when (val eventType = root.path("eventType").asText()) {
            "PRODUCT_STATUS_CHANGED" -> {
                val event = objectMapper.treeToValue(root, ProductStatusChangedEvent::class.java)
                eventProcessingService.processProductStatusChanged(event)
            }
            "PRODUCT_INVENTORY_UPDATED" -> {
                val event = objectMapper.treeToValue(root, ProductInventoryUpdatedEvent::class.java)
                eventProcessingService.processProductInventoryUpdated(event)
            }
            else -> throw IllegalArgumentException("Unsupported product eventType: $eventType")
        }
    }
}
