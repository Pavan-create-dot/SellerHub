package com.sellerhub.notification.repository

import com.sellerhub.notification.entity.Notification
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.mongodb.repository.MongoRepository

interface NotificationRepository : MongoRepository<Notification, String> {
    fun findByRecipientId(recipientId: String, pageable: Pageable): Page<Notification>
    fun findByEventType(eventType: String, pageable: Pageable): Page<Notification>
    fun findByRecipientIdAndEventType(recipientId: String, eventType: String, pageable: Pageable): Page<Notification>
}
