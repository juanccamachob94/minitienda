package com.minitienda.orders.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;

import com.minitienda.orders.config.AppProperties;

import org.springframework.scheduling.annotation.Scheduled;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.apache.kafka.clients.producer.ProducerRecord;

import java.util.concurrent.TimeUnit;

/**
 * El relay: lee lo pendiente del outbox, lo publica en Kafka y lo marca como publicado
 * OutboxPublisher
 */
@Component
public class OutboxPublisher {
    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final JdbcClient jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final int batchSize;

    public OutboxPublisher(JdbcClient jdbc, KafkaTemplate<String, String> kafka, AppProperties props) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.batchSize = props.outbox().batchSize();
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms}")
    public void publishPending() {
        for (OutboxEvent event : findPending())
            try {
                publish(event);
                markPublished(event.id());
            } catch (Exception ex) {
                // Paramos el lote: si siguiéramos, un evento posterior del mismo pedido saldría antes.
                log.warn(
                    "No se pudo pubicar el evento {} del outbox; se reintentará: {}",
                    event.id(),
                    ex.getMessage()
                );

                return;
            }
    }

    private List<OutboxEvent> findPending() {
        return jdbc.sql(
            """ 
                SELECT id, aggregate_id, event_type, topic, payload
                    FROM outbox
                WHERE published_at IS NULL
                ORDER BY id
                FETCH FIRST :limit ROWS ONLY
            """
        )
        .param("limit", batchSize)
        .query(OutboxEvent.class)
        .list();
    }

    private void publish(OutboxEvent event) throws Exception {
        ProducerRecord<String, String> record = new ProducerRecord<>(
            event.topic(),
            Long.toString(event.aggregateId()),
            event.payload()
        );
        record.headers().add(
            "eventType",
            event.eventType().getBytes(StandardCharsets.UTF_8)
        );

        kafka.send(record).get(10, TimeUnit.SECONDS);

        log.info(
            "Outbox {}: {} del pedido {} publicado en {}",
            event.id(),
            event.eventType(),
            event.aggregateId(),
            event.topic()
        );
    }

    private void markPublished(long id) {
        jdbc.sql("UPDATE outbox SET published_at = SYSTIMESTAMP WHERE id = :id")
            .param("id", id)
            .update();
    }
}
