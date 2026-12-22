package com.minitienda.inventory.messaging;

public class InvalidOrderEventException extends RuntimeException {
    public InvalidOrderEventException(long orderId, String detail) {
        super("Evento de pedido " + orderId + " inválido: " + detail);
    }
}
