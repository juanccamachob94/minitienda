package com.minitienda.inventory.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import org.springframework.messaging.handler.annotation.Header;

import org.springframework.kafka.support.KafkaHeaders;

import org.springframework.kafka.annotation.KafkaListener;
import com.minitienda.inventory.reservation.ReservationService;
import com.minitienda.inventory.reservation.ReservationLine;
import com.minitienda.inventory.reservation.ReservationResult;

import java.util.List;

@Component
public class OrderCreatedListener {
    private static final Logger log = LoggerFactory.getLogger(OrderCreatedListener.class);

    private final ReservationService reservations;
    private final InventoryResultPublisher publisher;

    public OrderCreatedListener(ReservationService reservations, InventoryResultPublisher publisher) {
        this.reservations = reservations;
        this.publisher = publisher;
    }

    @KafkaListener(topics = "${app.topics.orders-created}")
    public void onOrderCreated(
        OrderCreatedEvent event,
        @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
        @Header(KafkaHeaders.OFFSET) long offset
    ) {
        log.info(
            "Pedido {} recibido (partición {}, offset {})",
            event.orderId(),
            partition,
            offset
        );

        validate(event);

        List<ReservationLine> lines = event.items().stream()
            .map(item -> new ReservationLine(item.sku(), item.quantity()))
            .toList();

        ReservationResult result = reservations.reserve(event.orderId(), lines);

        if (result.replayed())
            log.warn(
                "Pedido {} ya estaba procesado: se reenvía el resultado {}",
                event.orderId(),
                result.status()
            );

        publisher.publish(event.orderId(), result);
    }

    private static void validate(OrderCreatedEvent event) {
        if (event.items() == null || event.items().isEmpty())
            throw new InvalidOrderEventException(event.orderId(), "no tiene items");
    }
}
