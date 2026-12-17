package com.sellerhub.catalog.dto;

import java.math.BigDecimal;

public record CreateProductRequest(
        String name,
        String description,
        String category,
        BigDecimal price,
        String sku,
        Integer stockQuantity
) {
}
