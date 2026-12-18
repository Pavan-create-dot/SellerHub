package com.sellerhub.catalog.integration;

import com.sellerhub.catalog.dto.CreateProductRequest;
import com.sellerhub.catalog.dto.CreateSellerRequest;
import com.sellerhub.catalog.dto.ProductResponse;
import com.sellerhub.catalog.dto.SellerResponse;
import com.sellerhub.catalog.entity.OutboxEvent;
import com.sellerhub.catalog.entity.OutboxStatus;
import com.sellerhub.catalog.event.OutboxPublisher;
import com.sellerhub.catalog.repository.OutboxEventRepository;
import com.sellerhub.catalog.service.ProductService;
import com.sellerhub.catalog.service.SellerService;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Testcontainers
class OutboxIntegrationTest {

    @Container
    static MongoDBContainer mongoDBContainer = new MongoDBContainer("mongo:7");

    @Container
    static KafkaContainer kafkaContainer = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.1"));

    @DynamicPropertySource
    static void overrideProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.mongodb.uri", mongoDBContainer::getReplicaSetUrl);
        registry.add("spring.kafka.bootstrap-servers", kafkaContainer::getBootstrapServers);
    }

    @Autowired
    private SellerService sellerService;

    @Autowired
    private ProductService productService;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private OutboxPublisher outboxPublisher;

    @Test
    void sellerAndProductApprovals_persistOutboxInTransactionAndPublishToKafka() {
        String userId = "tc-user-" + UUID.randomUUID();
        SellerResponse seller = sellerService.createSeller(userId, new CreateSellerRequest(
                "TC Store", "Testcontainers store", "tc@example.com"));
        sellerService.approveSeller(seller.id(), "admin-1");

        ProductResponse product = productService.createProduct(userId, new CreateProductRequest(
                "TC Keyboard", "Mechanical", "ELECTRONICS",
                new BigDecimal("99.99"), "TC-SKU-1", 10));
        productService.submitProduct(userId, product.id());
        productService.approveProduct(product.id(), "admin-1");

        outboxPublisher.publishPendingEvents();

        List<OutboxEvent> allEvents = outboxEventRepository.findAll();
        assertTrue(allEvents.size() >= 3);
        allEvents.forEach(evt -> {
            assertEquals(OutboxStatus.SENT, evt.getStatus());
            assertNotNull(evt.getSentAt());
        });

        Map<String, Object> consumerProps = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaContainer.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "outbox-it-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class
        );

        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(consumerProps)) {
            consumer.subscribe(List.of("seller.events", "product.events"));
            var records = consumer.poll(Duration.ofSeconds(10));
            assertFalse(records.isEmpty());
            boolean sawSellerApproved = false;
            boolean sawProductChanged = false;
            for (ConsumerRecord<String, String> record : records) {
                if ("seller.events".equals(record.topic()) && record.value().contains("SELLER_APPROVED")) {
                    sawSellerApproved = true;
                }
                if ("product.events".equals(record.topic()) && record.value().contains("PRODUCT_STATUS_CHANGED")) {
                    sawProductChanged = true;
                }
            }
            assertTrue(sawSellerApproved);
            assertTrue(sawProductChanged);
        }
    }
}
