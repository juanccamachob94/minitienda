package com.minitienda.inventory.messaging;

import org.springframework.boot.test.context.SpringBootTest;
import org.testcontainers.junit.jupiter.Testcontainers;

import org.testcontainers.junit.jupiter.Container;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;

import org.springframework.boot.test.context.TestConfiguration;

import org.testcontainers.oracle.OracleContainer;
import org.testcontainers.kafka.KafkaContainer;

import org.springframework.context.annotation.Bean;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.kafka.config.TopicBuilder;

import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ConsumerFactory;

import tools.jackson.databind.json.JsonMapper;
import org.springframework.jdbc.core.simple.JdbcClient;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.Consumer;

import java.util.List;
import java.time.Duration;

import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
class OrderCreatedFlowIT {
    private static final String ORDERS = "shop.orders.created";
    private static final String RESULTS = "shop.inventory.results";
    private static final String ORDERS_DLT = ORDERS + "-dlt";

    @Container
    @ServiceConnection
    static OracleContainer oracle = new OracleContainer("gvenzl/oracle-free:23-slim-faststart");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

    @TestConfiguration
    static class Topics {
        @Bean
        NewTopic ordersCreated() {
            return TopicBuilder.name(ORDERS).partitions(3).build();
        }

        @Bean
        NewTopic inventoryResults() {
            return TopicBuilder.name(RESULTS).partitions(3).build();
        }

        @Bean
        NewTopic ordersCreatedDlt() {
            return TopicBuilder.name(ORDERS_DLT).partitions(3).build();
        }
    }

    @Autowired
    KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    ConsumerFactory<String, String> consumerFactory;

    @Autowired
    JsonMapper jsonMapper;

    @Autowired
    JdbcClient jdbc;

    @Test
    void unPedidoValidoSeReservaYSePublicaRESERVED() throws Exception {
        int teclados = available("KB-001");

        kafkaTemplate.send(
            ORDERS,
            "8001",
            """
                {"eventId":"e-8001","orderId":8001,"items":[{"sku":"KB-001","quantity":2}]}
            """
        ).get();

        ConsumerRecord<String, String> record = awaitRecord(RESULTS, "8001");
        JsonNode json = jsonMapper.readTree(record.value());

        assertThat(json.propertyNames())
            .containsExactlyInAnyOrder("eventId", "occurredAt", "orderId", "status", "reason");

        assertThat(json.get("orderId").asLong()).isEqualTo(8001);
        assertThat(json.get("status").asString()).isEqualTo("RESERVED");
        assertThat(json.get("reason").isNull()).isTrue();
        assertThat(available("KB-001")).isEqualTo(teclados - 2);
    }

    @Test
    void sinStockSuficienteSePublicaREJECTEDConElMotivo() throws Exception {
        int monitores = available("MON-32");

        kafkaTemplate.send(
            ORDERS,
            "8002",
            """
                {"eventId":"e-8002","orderId":8002,"items":[{"sku":"MON-32","quantity":999}]}
            """
        ).get();

        JsonNode json = jsonMapper.readTree(awaitRecord(RESULTS, "8002").value());

        assertThat(json.get("status").asString()).isEqualTo("REJECTED");
        assertThat(json.get("reason").asString()).contains("MON-32");
        assertThat(available("MON-32")).isEqualTo(monitores);
    }

    @Test
    void unEventoSinItemsTerminaEnLaDlt() throws Exception {
        kafkaTemplate.send(
            ORDERS,
            "8003",
            """
                {"eventId":"e-8003","orderId":8003}
            """
        ).get();

        ConsumerRecord<String, String> record = awaitRecord(ORDERS_DLT, "8003");

        assertThat(record.value()).contains("\"orderId\":8003");
        assertThat(header(record, "kafka_dlt-exception-cause-fqcn"))
            .isEqualTo(InvalidOrderEventException.class.getName());
    }

    private ConsumerRecord<String, String> awaitRecord(String topic, String key) {
        try (Consumer<String, String> consumer = consumerFactory.createConsumer("it-" + topic + "-" + key, null)) {
            consumer.subscribe(List.of(topic));

            long deadline = System.currentTimeMillis() + 30_000;
            while(System.currentTimeMillis() < deadline)
                for(ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(500)))
                    if (key.equals(record.key()))
                        return record;

        }

        throw new AssertionError("No llegó ningún mensaje con clave " + key + " a " + topic + " en 30s");
    }

    private int available(String sku) {
        return jdbc.sql("SELECT available FROM stock WHERE sku = :sku")
            .param("sku", sku)
            .query(Integer.class)
            .single();

    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        return new String(record.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
    }
}
