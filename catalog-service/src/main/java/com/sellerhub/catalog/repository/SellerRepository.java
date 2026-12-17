package com.sellerhub.catalog.repository;

import com.sellerhub.catalog.entity.Seller;
import com.sellerhub.catalog.entity.SellerStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface SellerRepository extends MongoRepository<Seller, String> {

    Optional<Seller> findByUserId(String userId);

    boolean existsByUserId(String userId);

    Page<Seller> findByStatus(SellerStatus status, Pageable pageable);
}
