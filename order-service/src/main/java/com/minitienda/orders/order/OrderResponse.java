package com.minitienda.orders.order;

import java.util.List;
import java.math.BigDecimal;
import java.time.Instant;

public record OrderResponse(
    long id,
    String customerEmail,
    OrderStatus status,
    String statusReason,
    BigDecimal total,
    Instant createdAt,
    Instant updatedAt,
    List<Item> items
) {
    public record Item(String sku, int quantity, BigDecimal unitPrice, BigDecimal lineTotal) {}

    public static OrderResponse from(OrderEntity order) {
        List<Item> items = order.getItems().stream()
            .map(item -> new Item(item.getSku(), item.getQuantity(), item.getUnitPrice(), item.getLineTotal()))
            .toList();

        return new OrderResponse(
            order.getId(),
            order.getCustomerEmail(),
            order.getStatus(),
            order.getStatusReason(),
            order.getTotal(),
            order.getCreatedAt(),
            order.getUpdatedAt(),
            items
        );
    }
}
