package com.minitienda.inventory.messaging;

import java.util.List;
import java.time.Instant;
import java.math.BigDecimal;

public record OrderCreatedEvent(
    String eventId,
    Instant occurredAt,
    long orderId,
    String customerEmail,
    BigDecimal total,
    List<Item> items
) {
    public record Item(String sku, int quantity, BigDecimal unitPrice) {}
}
