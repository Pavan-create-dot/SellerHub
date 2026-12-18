package com.sellerhub.notification

import com.fasterxml.jackson.databind.ObjectMapper
import com.sellerhub.notification.entity.AuditLog
import com.sellerhub.notification.event.SellerApprovedEvent
import com.sellerhub.notification.repository.AuditLogRepository
import com.sellerhub.notification.repository.NotificationRepository
import com.sellerhub.notification.service.AuditLogWriter
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Keys
import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.clients.consumer.KafkaConsumer
import org.apache.kafka.common.serialization.StringDeserializer
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.doAnswer
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.testcontainers.containers.KafkaContainer
import org.testcontainers.containers.MongoDBContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.utility.DockerImageName
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.time.Instant
import java.util.Date
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class NotificationIntegrationTest {

    companion object {
        @Container
        @JvmStatic
        val mongoDBContainer = MongoDBContainer("mongo:7")

        @Container
        @JvmStatic
        val kafkaContainer = KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.1"))

        @DynamicPropertySource
        @JvmStatic
        fun overrideProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.data.mongodb.uri", mongoDBContainer::getReplicaSetUrl)
            registry.add("spring.kafka.bootstrap-servers", kafkaContainer::getBootstrapServers)
        }
    }

    @Autowired
    private lateinit var kafkaTemplate: KafkaTemplate<String, String>

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Autowired
    private lateinit var notificationRepository: NotificationRepository

    @Autowired
    private lateinit var auditLogRepository: AuditLogRepository

    @MockitoSpyBean
    private lateinit var auditLogWriter: AuditLogWriter

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Value("\${jwt.secret}")
    private lateinit var jwtSecret: String

    @Test
    fun duplicateEvent_createsOneRecordInEachCollection() {
        val eventId = UUID.randomUUID().toString()
        val sellerId = "seller-dup-${UUID.randomUUID()}"
        val payload = objectMapper.writeValueAsString(
            SellerApprovedEvent(
                eventId = eventId,
                eventType = "SELLER_APPROVED",
                version = "1.0",
                occurredAt = Instant.now(),
                sellerId = sellerId,
                userId = "user-1",
                businessName = "Dup Store",
                contactEmail = "dup@example.com",
                approvedBy = "admin-1"
            )
        )

        kafkaTemplate.send("seller.events", sellerId, payload).get()
        kafkaTemplate.send("seller.events", sellerId, payload).get()

        await().atMost(Duration.ofSeconds(15)).untilAsserted {
            assertEquals(1, notificationRepository.findAll().count { it.eventId == eventId })
            assertEquals(1, auditLogRepository.findAll().count { it.eventId == eventId })
        }
    }

    @Test
    fun failureOnSecondWrite_isCompletedOnRetry() {
        val eventId = UUID.randomUUID().toString()
        val sellerId = "seller-retry-${UUID.randomUUID()}"
        val attempts = AtomicInteger(0)

        doAnswer { invocation ->
            val arg = invocation.getArgument<AuditLog>(0)
            if (arg.eventId == eventId && attempts.incrementAndGet() == 1) {
                throw RuntimeException("Simulated transient Mongo failure on audit_logs")
            }
            invocation.callRealMethod()
        }.`when`(auditLogWriter).save(anyAuditLog())

        val payload = objectMapper.writeValueAsString(
            SellerApprovedEvent(
                eventId = eventId,
                eventType = "SELLER_APPROVED",
                version = "1.0",
                occurredAt = Instant.now(),
                sellerId = sellerId,
                userId = "user-2",
                businessName = "Retry Store",
                contactEmail = "retry@example.com",
                approvedBy = "admin-1"
            )
        )

        kafkaTemplate.send("seller.events", sellerId, payload).get()

        await().atMost(Duration.ofSeconds(15)).untilAsserted {
            assertEquals(1, notificationRepository.findAll().count { it.eventId == eventId })
            assertEquals(1, auditLogRepository.findAll().count { it.eventId == eventId })
            assertTrue(attempts.get() >= 2)
        }
    }

    @Test
    fun badMessage_isRoutedToDlt() {
        val badPayload = "{invalid-json-${UUID.randomUUID()}"
        kafkaTemplate.send("product.events", "bad-key", badPayload).get()

        val consumerProps = mapOf(
            ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG to kafkaContainer.bootstrapServers,
            ConsumerConfig.GROUP_ID_CONFIG to "dlt-check-${UUID.randomUUID()}",
            ConsumerConfig.AUTO_OFFSET_RESET_CONFIG to "earliest",
            ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG to StringDeserializer::class.java,
            ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG to StringDeserializer::class.java
        )

        KafkaConsumer<String, String>(consumerProps).use { consumer ->
            consumer.subscribe(listOf("product.events.DLT"))
            await().atMost(Duration.ofSeconds(15)).untilAsserted {
                val records = consumer.poll(Duration.ofMillis(500))
                assertTrue(records.any { it.value() == badPayload })
            }
        }
    }

    @Test
    fun adminEndpoints_requireAdminRole() {
        mockMvc.perform(get("/api/v1/notifications"))
            .andExpect(status().isUnauthorized)

        val sellerToken = mintToken("user-seller", "SELLER")
        mockMvc.perform(
            get("/api/v1/notifications").header("Authorization", "Bearer $sellerToken")
        ).andExpect(status().isForbidden)

        val adminToken = mintToken("user-admin", "ADMIN")
        mockMvc.perform(
            get("/api/v1/notifications").header("Authorization", "Bearer $adminToken")
        ).andExpect(status().isOk)

        mockMvc.perform(
            get("/api/v1/audit-logs").header("Authorization", "Bearer $adminToken")
        ).andExpect(status().isOk)
    }

    private fun anyAuditLog(): AuditLog {
        org.mockito.ArgumentMatchers.any(AuditLog::class.java)
        return AuditLog(
            eventId = "",
            eventType = "",
            entityType = "",
            entityId = "",
            actorId = "",
            occurredAt = Instant.EPOCH
        )
    }

    private fun mintToken(userId: String, role: String): String {
        val key = Keys.hmacShaKeyFor(jwtSecret.toByteArray(StandardCharsets.UTF_8))
        return Jwts.builder()
            .subject(userId)
            .claim("role", role)
            .issuedAt(Date())
            .expiration(Date(System.currentTimeMillis() + 60_000))
            .signWith(key)
            .compact()
    }
}
