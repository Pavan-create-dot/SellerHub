package com.sellerhub.catalog.repository;

import com.sellerhub.catalog.entity.OutboxEvent;
import com.sellerhub.catalog.entity.OutboxStatus;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface OutboxEventRepository extends MongoRepository<OutboxEvent, String> {
    List<OutboxEvent> findTop50ByStatusOrderByCreatedAtAsc(OutboxStatus status);
}
