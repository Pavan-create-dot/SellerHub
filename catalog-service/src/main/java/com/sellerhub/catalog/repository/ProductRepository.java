package com.sellerhub.catalog.repository;

import com.sellerhub.catalog.entity.Product;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface ProductRepository extends MongoRepository<Product, String> {

    Optional<Product> findByIdAndSellerId(String id, String sellerId);

    boolean existsBySellerIdAndSku(String sellerId, String sku);
}
