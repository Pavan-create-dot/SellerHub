package com.sellerhub.notification.repository

import com.sellerhub.notification.entity.AuditLog
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.mongodb.repository.MongoRepository

interface AuditLogRepository : MongoRepository<AuditLog, String> {
    fun findByEntityType(entityType: String, pageable: Pageable): Page<AuditLog>
    fun findByEntityId(entityId: String, pageable: Pageable): Page<AuditLog>
    fun findByEntityTypeAndEntityId(entityType: String, entityId: String, pageable: Pageable): Page<AuditLog>
}
