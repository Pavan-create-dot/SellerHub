package com.sellerhub.catalog.dto;

import com.sellerhub.catalog.entity.Seller;
import com.sellerhub.catalog.entity.SellerStatus;

import java.time.Instant;

public record SellerResponse(
        String id,
        String userId,
        String businessName,
        String description,
        String contactEmail,
        SellerStatus status,
        String rejectionReason,
        String reviewedBy,
        Instant reviewedAt,
        Instant createdAt,
        Instant updatedAt
) {
    public static SellerResponse from(Seller seller) {
        return new SellerResponse(
                seller.getId(),
                seller.getUserId(),
                seller.getBusinessName(),
                seller.getDescription(),
                seller.getContactEmail(),
                seller.getStatus(),
                seller.getRejectionReason(),
                seller.getReviewedBy(),
                seller.getReviewedAt(),
                seller.getCreatedAt(),
                seller.getUpdatedAt()
        );
    }
}
