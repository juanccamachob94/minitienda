package com.minitienda.inventory.messaging;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.apache.kafka.clients.producer.RecordMetadata;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;

import com.minitienda.inventory.reservation.ReservationResult;

import tools.jackson.databind.json.JsonMapper;

@Component
public class InventoryResultPublisher {
    private static final Logger log = LoggerFactory.getLogger(InventoryResultPublisher.class);

    private final KafkaTemplate<String, String> kafka;
    private final JsonMapper jsonMapper;
    private final AppTopics topics;

    public InventoryResultPublisher(KafkaTemplate<String, String> kafka, JsonMapper jsonMapper, AppTopics topics) {
        this.kafka = kafka;
        this.jsonMapper = jsonMapper;
        this.topics = topics;
    }

    public void publish(long orderId, ReservationResult result) {
        InventoryResultEvent event = buildInventoryResultEvent(orderId, result);
        String key = Long.toString(orderId);
        String json = this.jsonMapper.writeValueAsString(event);

        try {
            SendResult<String, String> sent =
                this.kafka.send(this.topics.inventoryResults(), key, json).get(10, TimeUnit.SECONDS);

            RecordMetadata recordMetadata = sent.getRecordMetadata();

            log.info(
                "Resultado {} del pedido {} publicado en {}-{}@{}",
                result.status(),
                orderId,
                recordMetadata.topic(),
                recordMetadata.partition(),
                recordMetadata.offset()
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrumpido publicando el resultado del pedido " + orderId, ex);
        } catch (ExecutionException | TimeoutException ex) {
            throw new IllegalStateException("No se pudo publicar el resultado del pedido " + orderId, ex);
        }
    }

    private static InventoryResultEvent buildInventoryResultEvent(long orderId, ReservationResult result) {
        return new InventoryResultEvent(
            UUID.randomUUID().toString(),
            Instant.now(),
            orderId,
            result.status(),
            result.reason()
        );
    }
}
