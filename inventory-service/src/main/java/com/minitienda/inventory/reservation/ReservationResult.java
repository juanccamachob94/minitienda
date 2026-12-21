package com.minitienda.inventory.reservation;

public record ReservationResult(
    ReservationStatus status,
    String reason,
    boolean replayed
) {}
