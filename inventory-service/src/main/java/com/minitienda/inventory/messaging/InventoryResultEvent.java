package com.minitienda.inventory.messaging;

import java.time.Instant;

import com.minitienda.inventory.reservation.ReservationStatus;

public record InventoryResultEvent(
    String eventId,
    Instant occurredAt,
    long orderId,
    ReservationStatus status,
    String reason
) {}
