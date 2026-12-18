package com.sellerhub.notification.entity

import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.index.Indexed
import org.springframework.data.mongodb.core.mapping.Document
import java.time.Instant

enum class NotificationStatus {
    RECORDED,
    FAILED
}

@Document(collection = "notifications")
data class Notification(
    @Id
    val id: String? = null,
    @Indexed(unique = true)
    val eventId: String,
    val eventType: String,
    val recipientId: String,
    val recipientEmail: String? = null,
    val subject: String,
    val message: String,
    val status: NotificationStatus = NotificationStatus.RECORDED,
    val createdAt: Instant = Instant.now()
)
