package com.minitienda.inventory.reservation;

public class InvalidReservationException extends RuntimeException {
    public InvalidReservationException(long orderId, Throwable cause) {
        super("Reserva inválida para el pedido " + orderId, cause);
    }
}
