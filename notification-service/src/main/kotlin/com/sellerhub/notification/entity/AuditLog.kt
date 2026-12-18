package com.sellerhub.notification.entity

import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.index.Indexed
import org.springframework.data.mongodb.core.mapping.Document
import java.time.Instant

@Document(collection = "audit_logs")
data class AuditLog(
    @Id
    val id: String? = null,
    @Indexed(unique = true)
    val eventId: String,
    val eventType: String,
    val entityType: String,
    val entityId: String,
    val actorId: String,
    val details: Map<String, Any?> = emptyMap(),
    val occurredAt: Instant,
    val processedAt: Instant = Instant.now()
)
