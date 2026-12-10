package com.minitienda.inventory.product;

import java.math.BigDecimal;

public record Product(
        String sku,
        String name,
        String description,
        String category,
        BigDecimal price,
        int available,
        int reserved) {
}
