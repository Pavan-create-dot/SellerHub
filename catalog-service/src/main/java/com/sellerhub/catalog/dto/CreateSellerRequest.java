package com.sellerhub.catalog.dto;

public record CreateSellerRequest(
        String businessName,
        String description,
        String contactEmail
) {
}
