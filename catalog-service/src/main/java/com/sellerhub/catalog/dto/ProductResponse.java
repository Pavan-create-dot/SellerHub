package com.sellerhub.catalog.dto;

import com.sellerhub.catalog.entity.Product;
import com.sellerhub.catalog.entity.ProductStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record ProductResponse(
        String id,
        String sellerId,
        String name,
        String description,
        String category,
        BigDecimal price,
        String sku,
        Integer stockQuantity,
        ProductStatus status,
        String rejectionReason,
        String reviewedBy,
        Instant reviewedAt,
        Instant createdAt,
        Instant updatedAt
) {
    public static ProductResponse from(Product product) {
        return new ProductResponse(
                product.getId(),
                product.getSellerId(),
                product.getName(),
                product.getDescription(),
                product.getCategory(),
                product.getPrice(),
                product.getSku(),
                product.getStockQuantity(),
                product.getStatus(),
                product.getRejectionReason(),
                product.getReviewedBy(),
                product.getReviewedAt(),
                product.getCreatedAt(),
                product.getUpdatedAt()
        );
    }
}
