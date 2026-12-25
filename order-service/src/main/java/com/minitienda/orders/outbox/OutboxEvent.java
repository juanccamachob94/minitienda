package com.minitienda.orders.outbox;

public record OutboxEvent(
    long id,
    long aggregateId,
    String eventType,
    String topic,
    String payload
) {}
