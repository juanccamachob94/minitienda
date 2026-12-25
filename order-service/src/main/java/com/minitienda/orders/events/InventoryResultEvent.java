package com.minitienda.orders.events;

import java.time.Instant;

public record InventoryResultEvent(
    String eventId,
    Instant occurredAt,
    long orderId,
    String status,
    String reason
) {}
