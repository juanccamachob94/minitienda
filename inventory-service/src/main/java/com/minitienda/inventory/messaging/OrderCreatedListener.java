package com.minitienda.inventory.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import org.springframework.messaging.handler.annotation.Header;

import org.springframework.kafka.support.KafkaHeaders;

import org.springframework.kafka.annotation.KafkaListener;

@Component
public class OrderCreatedListener {
    private static final Logger log = LoggerFactory.getLogger(OrderCreatedListener.class);

    @KafkaListener(topics = "${app.topics.orders-created}")
    public void onOrderCreated(
        OrderCreatedEvent event,
        @Header(KafkaHeaders.RECEIVED_KEY) String key,
        @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
        @Header(KafkaHeaders.OFFSET) long offset
    ) {
        log.info(
            "Pedido {} recibido (clave {}, partición {}, offset {}): {} líneas",
            event.orderId(),
            key,
            partition,
            offset,
            event.items().size()
        );

        for (OrderCreatedEvent.Item item : event.items())
            log.info("  {} x {}", item.sku(), item.quantity());
    }
}
