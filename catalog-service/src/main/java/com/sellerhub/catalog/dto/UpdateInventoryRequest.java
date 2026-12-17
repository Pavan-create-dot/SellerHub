package com.sellerhub.catalog.dto;

import java.math.BigDecimal;

public record UpdateInventoryRequest(
        BigDecimal price,
        Integer stockQuantity
) {
}
