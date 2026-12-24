package com.minitienda.orders.inventory;

import java.math.BigDecimal;

/**
 * Sólo lo que order-service necesita del producto. Jackson ignora el resto de campos.
 * ProductInfo
 * @param sku
 * @param price
 */
public record ProductInfo(String sku, BigDecimal price) {}
