package com.sellerhub.notification.controller

import com.sellerhub.notification.entity.AuditLog
import com.sellerhub.notification.repository.AuditLogRepository
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.web.PageableDefault
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/audit-logs")
class AuditLogController(
    private val auditLogRepository: AuditLogRepository
) {

    @GetMapping
    fun listAuditLogs(
        @RequestParam(required = false) entityType: String?,
        @RequestParam(required = false) entityId: String?,
        @PageableDefault(size = 20) pageable: Pageable
    ): Page<AuditLog> = when {
        !entityType.isNullOrBlank() && !entityId.isNullOrBlank() ->
            auditLogRepository.findByEntityTypeAndEntityId(entityType, entityId, pageable)
        !entityType.isNullOrBlank() ->
            auditLogRepository.findByEntityType(entityType, pageable)
        !entityId.isNullOrBlank() ->
            auditLogRepository.findByEntityId(entityId, pageable)
        else ->
            auditLogRepository.findAll(pageable)
    }
}
