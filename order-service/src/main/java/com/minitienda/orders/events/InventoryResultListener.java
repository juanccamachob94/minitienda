package com.minitienda.orders.events;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.minitienda.orders.order.OrderProcedures;
import com.minitienda.orders.order.OrderStatus;

@Component
public class InventoryResultListener {
    private static final Logger log = LoggerFactory.getLogger(InventoryResultListener.class);

    private final OrderProcedures procedures;

    public InventoryResultListener(OrderProcedures procedures) {
        this.procedures = procedures;
    }

    @KafkaListener(topics = "${app.topics.inventory-results}")
    public void onInventoryResult(InventoryResultEvent event) {
        OrderStatus newStatus = "RESERVED".equals(event.status()) ? OrderStatus.CONFIRMED : OrderStatus.REJECTED;

        boolean changed = procedures.changeStatus(event.orderId(), newStatus, event.reason());

        if (changed)
            log.info("Pedido {} pasó a {}", event.orderId(), newStatus);
        else
            log.info("Pedido {} ya estaba en {}: evento duplicado ignorado", event.orderId(), newStatus);
    }
}
