package com.sellerhub.notification.controller

import com.sellerhub.notification.entity.Notification
import com.sellerhub.notification.repository.NotificationRepository
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.web.PageableDefault
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/notifications")
class NotificationController(
    private val notificationRepository: NotificationRepository
) {

    @GetMapping
    fun listNotifications(
        @RequestParam(required = false) recipientId: String?,
        @RequestParam(required = false) eventType: String?,
        @PageableDefault(size = 20) pageable: Pageable
    ): Page<Notification> = when {
        !recipientId.isNullOrBlank() && !eventType.isNullOrBlank() ->
            notificationRepository.findByRecipientIdAndEventType(recipientId, eventType, pageable)
        !recipientId.isNullOrBlank() ->
            notificationRepository.findByRecipientId(recipientId, pageable)
        !eventType.isNullOrBlank() ->
            notificationRepository.findByEventType(eventType, pageable)
        else ->
            notificationRepository.findAll(pageable)
    }
}
